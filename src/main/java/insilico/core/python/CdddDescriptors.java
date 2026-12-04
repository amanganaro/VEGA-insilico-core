package insilico.core.python;

import java.nio.charset.StandardCharsets;
import insilico.core.exception.*;
import insilico.core.model.runner.iInsilicoModelRunnerMessenger;
import insilico.core.tools.utils.FileUtilities;
import insilico.core.tools.utils.VegaFolders;
import insilico.core.tools.utils.VegaFolders.VegaFolder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.SystemUtils;

import java.io.*;
import java.net.ConnectException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@Slf4j
public class CdddDescriptors {

    /** Column of the CDDD descriptor files holding the SMILES of the molecule, in the CDDD canonical form. */
    private static final String CDDD_SMILES_COLUMN = "smiles";

    /**
     * Versioned name of the CDDD calculator this Core expects, as in VEGA-python-models
     * ({@code descriptors/cddd_<version>}). It names both the resource zip, {@code /descriptor/<name>.zip}, and the
     * folder it is extracted to, exactly as a Python model's reference name does: a new CDDD release has a new name,
     * so an installation never mistakes the files of an older release for the current ones.
     */
    public static final String CDDD_REFERENCE_NAME = "cddd_1_1_0";

    /** First release of InSilico:VegaResources-Cddd that carries {@link #CDDD_REFERENCE_NAME}. */
    private static final String REQUIRED_RESOURCES_VERSION = "1.2.0";

    /** Classpath location of the zip, provided by InSilico:VegaResources-Cddd. */
    private static final String RESOURCE_ZIP = "/descriptor/" + CDDD_REFERENCE_NAME + ".zip";

    /** The script that computes the descriptors, extracted from the zip. */
    private static final String SCRIPT_NAME = "app-cddd.py";

    /** The trained encoder weights, extracted from the zip and read by the script from the folder next to it. */
    private static final String ENCODER_WEIGHTS = "encoder_model/cddd_encoder.npz";

    /** Name of the unversioned CDDD folder of the releases before {@link #CDDD_REFERENCE_NAME}. */
    private static final String LEGACY_FOLDER_NAME = "cddd";

    /** Prefix of every versioned CDDD folder. */
    private static final String VERSIONED_FOLDER_PREFIX = "cddd_";

    Communication communication;
    private Path pathToExternalFolder;
    private Path pathToVEGAFolder;
    private List<String> smilesList;
    private Map<String, String> smilesFileMap;
    private String descriptorDirectory;
    private String inputSmilesFileName;
    protected iInsilicoModelRunnerMessenger messenger;

    public CdddDescriptors(List<String> smilesList, boolean bypassCheckCondaEnv, iInsilicoModelRunnerMessenger messenger) throws InitFailureException, InitFailurePythonException {

        this.messenger = Objects.requireNonNullElseGet(messenger, () -> new iInsilicoModelRunnerMessenger() {
            @Override
            public void SendMessage(String msg) {
                System.out.println(msg);
            }

            @Override
            public void UpdateProgress() {
                System.out.println("No progress update");
            }
        });
        try {
            communication = new Communication();
        }catch (IOException e){
            log.error("Communication class can not be initialized: {}", e.getMessage());
            throw new InitFailurePythonException(e.getMessage());
        }

        // check if conda or conda pack is installed
        try {
            if (SystemUtils.IS_OS_WINDOWS) {
                if (!checkIfThereIsCondaPackEnv()) {
                    if (!communication.checkConda()) {
                        communication.installConda();
                    }
                }
            } else if (SystemUtils.IS_OS_MAC) {
                if (!communication.checkConda()) {
                    communication.installConda();
                }
            } else if (SystemUtils.IS_OS_LINUX) {
                if (!communication.checkConda()) {
                    communication.installConda();
                }
            }
        }catch (IOException | InterruptedException e){
            log.error("Error installing conda: {}", e.getMessage());
            throw new InitFailurePythonException(e.getMessage());
        }

        // the zip has the versioned CDDD folder at its top, so it is extracted into the descriptors folder
        pathToExternalFolder = VegaFolders.cddd(CDDD_REFERENCE_NAME);
        pathToVEGAFolder = VegaFolders.get(VegaFolder.DESCRIPTORS);

        try {
            if(smilesList != null &&  !smilesList.isEmpty()) {
                File f = File.createTempFile("input-smiles", ".csv");
                inputSmilesFileName = f.getAbsolutePath();
                f = Files.createTempDirectory("cddd-descriptors").toFile();
                descriptorDirectory = f.getAbsolutePath();
            }

            setSupportFiles();

            if (!bypassCheckCondaEnv) {

                if (SystemUtils.IS_OS_WINDOWS && checkIfThereIsCondaPackEnv()) {
                    boolean isEnvSet = configurePythonEnv();
                    if (!isEnvSet) {
                        throw new InitFailurePythonException("Python environment " + getPythonEnv() + " not set");
                    }
                }
                else{
                    boolean isEnvSet = configureCondaEnv();
                    if (!isEnvSet) {
                        throw new InitFailurePythonException("Conda environment " + getCondaEnv() + " not set");
                    }
                }
            }
        } catch (IOException e) {
            log.error(e.getMessage());
            throw new InitFailurePythonException("Error in creating cddd support files. Conda environment " + getCondaEnv() + " not set");
        } catch (InterruptedException e) {
            log.error(e.getMessage());
            throw new InitFailurePythonException("Conda environment " + getCondaEnv() + " not set");
        }
        this.smilesList=smilesList;
    }

    /***
     * Writes the input file of the CDDD script: one SMILES per line.
     * <p>
     * Nothing is added to the list, neither here nor in {@code app-cddd.py}: the descriptors of a molecule do not
     * depend on which molecules are computed with it. The encoder multiplies matrices of a fixed number of rows,
     * padding the last block with empty rows, so the math library always sees the same shape and sums in the same
     * order. This replaced the filler molecules up to a multiple of 128 rows that the TensorFlow script used to add.
     * The guarantee holds within one installation; the README of VEGA-python-models explains what depends on the
     * installed BLAS.
     * @param inputFile path of the file to write
     * @throws GenericFailureException if the file cannot be written
     */
    public void prepareInputData(String inputFile) throws GenericFailureException {
        StringBuilder sb=new StringBuilder();
        sb.append("smiles\n");
        for (String smiles:smilesList) {
            sb.append(smiles).append("\n");
        }

        FileUtilities.WriteByteArrayToFile(inputFile,sb.toString().getBytes(StandardCharsets.UTF_8));
        log.info("Prepared input file with {} molecules.", smilesList.size());
    }

    /***
     * Calculate cddd descriptors from cddd library. It executes a python script that calculate from a csv input file
     * the 512 descriptors and for each smiles generates a csv file within the correspondent descriptors
     * @return true if the computation went smoothly otherwise false
     */
    public boolean calculateDescriptors() throws GenericFailureException {
        try {
            prepareInputData(inputSmilesFileName);

            log.info("Start to calculate descriptors");
            String pathToScriptFile = pathToExternalFolder.resolve(SCRIPT_NAME).toString();
//            boolean result = communication.executeScriptInCondaEnv(getCondaEnv(), pathToScriptFile,
//                    "--input \"" + inputSmilesFileName+"\"",
//                    " --output \"" + descriptorDirectory+"\"");
            boolean result = communication.executePureCommandInPythonEnv(getPythonEnv(), pathToScriptFile,
                    "--input", inputSmilesFileName, "--output", descriptorDirectory);
            if (result) {
                for (int i = 0; i < smilesList.size(); i++) {
                    if (smilesFileMap == null) {
                        smilesFileMap = new HashMap<>();
                    }
                    smilesFileMap.put(smilesList.get(i), descriptorDirectory + File.separator + i + ".csv");
                }
            }
            else{
                dispose();
            }

            log.info("Finish to calculate descriptors");
            return result;

        }catch(IOException | InterruptedException ex){
            log.error(ex.getMessage());
            throw new GenericFailureException(ex.getMessage());
        }
    }

    /**
     * @return the environment the CDDD script runs in: the one of the Python models, since the NumPy encoder needs
     * nothing beyond NumPy, pandas and RDKit (the TensorFlow 1.10 environment {@code VEGA_cddd_V2} is no longer used)
     */
    public String getCondaEnv(){
        return "VEGA_global_V3";
    }

    /** @return the same environment as {@link #getCondaEnv()} */
    public String getPythonEnv(){
        return "VEGA_global_V3";
    }

    /**
     * Extracts the CDDD zip ({@value #RESOURCE_ZIP}) into the descriptors folder, unless this version is already
     * there. The zip holds the script {@code app-cddd.py}, the modules it imports, the environment files and the
     * trained encoder weights, which the script reads from the folder next to it: everything stays under
     * {@link VegaFolders#cddd(String)}.
     * <p>
     * As for the Python models, the folder is named after the CDDD version, so its presence is the version check:
     * an installation holding an older CDDD release does not have this folder and extracts it. Once the current
     * version is in place, the folders of older releases are deleted, the unversioned {@code cddd} folder included.
     *
     * @throws InitFailurePythonException if the zip cannot be extracted or does not hold the expected files
     * @throws PythonModelResourceNotFoundException if the zip is not on the classpath
     */
    public void setSupportFiles() throws InitFailurePythonException {

        try {

            if (!isExtracted()) {
                if (messenger != null) {
                    messenger.SendMessage("CDDD descriptors package is extracting support files");
                }
                // a partial extraction would be taken for a complete one next time
                VegaFolders.remove(pathToExternalFolder);

                log.info("Start to extract {}.", RESOURCE_ZIP);

                // The CDDD calculator is not part of the Core: it comes from the InSilico:VegaResources-Cddd
                // artifact, which the model modules using CDDD descriptors declare as a dependency
                InputStream is = getClass().getResourceAsStream(RESOURCE_ZIP);
                if (is == null) {
                    log.error("File {} not found on the classpath", RESOURCE_ZIP);
                    throw new PythonModelResourceNotFoundException("File " + RESOURCE_ZIP + " not found on the "
                            + "classpath: this Core needs InSilico:VegaResources-Cddd " + REQUIRED_RESOURCES_VERSION
                            + " or a later release carrying " + CDDD_REFERENCE_NAME);
                }

                File zipFile = File.createTempFile("insilico-cddd-", ".zip");
                zipFile.deleteOnExit();
                try(
                        InputStream in = is;
                        OutputStream out = new FileOutputStream(zipFile)
                ){
                    in.transferTo(out);
                }
                VegaFolders.ensure(pathToVEGAFolder);
                FileUtilities.extractFilesFromZip(zipFile.getAbsolutePath(), pathToVEGAFolder.toString());
                zipFile.delete();
                log.info("Extracted {} into {}", RESOURCE_ZIP, pathToVEGAFolder);

                if (!isExtracted()) {
                    throw new IOException(RESOURCE_ZIP + " does not contain " + CDDD_REFERENCE_NAME + "/"
                            + SCRIPT_NAME + " and " + CDDD_REFERENCE_NAME + "/" + ENCODER_WEIGHTS);
                }
            } else {
                log.info("CDDD support files already extracted in {}", pathToExternalFolder);
            }
        }
        catch(IOException ex){
            try {
                VegaFolders.remove(pathToExternalFolder);
            } catch (IOException e) {
                log.error("Unable to clean up the CDDD folder {}: {}", pathToExternalFolder, e.getMessage());
            }
            log.error("CDDD support files not extracted: {}", ex.getMessage());
            throw new InitFailurePythonException(ex.getMessage());
        }

        removeObsoleteVersions();
    }

    /** @return true if the folder of this CDDD version holds the script and the encoder weights */
    private boolean isExtracted() {
        return Files.isRegularFile(pathToExternalFolder.resolve(SCRIPT_NAME))
                && Files.isRegularFile(pathToExternalFolder.resolve(ENCODER_WEIGHTS));
    }

    /**
     * Deletes the CDDD folders of other releases from the descriptors folder: the unversioned {@code cddd} folder of
     * the releases before {@link #CDDD_REFERENCE_NAME}, which alone holds a 635 MB TensorFlow checkpoint, and any
     * other {@code cddd_*} folder. Nothing else in the descriptors folder is touched. A folder that cannot be
     * deleted is only logged: it does not prevent the descriptors from being computed.
     */
    private void removeObsoleteVersions() {
        if (!Files.isDirectory(pathToVEGAFolder)) {
            return;
        }
        List<Path> obsolete = new ArrayList<>();
        try (var content = Files.list(pathToVEGAFolder)) {
            content.filter(Files::isDirectory)
                    .filter(folder -> !folder.equals(pathToExternalFolder))
                    .filter(folder -> {
                        String name = folder.getFileName().toString();
                        return name.equals(LEGACY_FOLDER_NAME) || name.startsWith(VERSIONED_FOLDER_PREFIX);
                    })
                    .forEach(obsolete::add);
        } catch (IOException ex) {
            log.warn("Unable to look for obsolete CDDD folders in {}: {}", pathToVEGAFolder, ex.getMessage());
            return;
        }
        for (Path folder : obsolete) {
            try {
                VegaFolders.remove(folder);
                log.info("Removed the CDDD folder of another release: {}", folder);
            } catch (IOException | IllegalArgumentException ex) {
                log.warn("Unable to remove the obsolete CDDD folder {}: {}", folder, ex.getMessage());
            }
        }
    }


    /***
     * Checks that the conda environment the CDDD script runs in exists and, if it does not, creates it from the
     * environment file extracted next to the script.
     * @return true if the environment is ready
     */
    public boolean configureCondaEnv() throws InterruptedException, IOException {

        if (messenger != null) {
            messenger.SendMessage("CDDD descriptors checking conda environment.");
        }

        boolean isSet = communication.checkCondaEnv(getCondaEnv());

        if(!isSet) {
            Path pathToEnvFile = Paths.get(pathToExternalFolder.toString(), getCondaEnv()+".yml");
            if (messenger != null) {
                messenger.SendMessage("CDDD descriptors installing conda environment.");
            }
            isSet = communication.configureCondaEnv(getCondaEnv(), pathToEnvFile);
            if (!isSet) {
                log.error("Error in set up conda environment {}", getCondaEnv());
            }

            log.info("Conda environment {} set up {}", getCondaEnv(), isSet ? "correctly": "failed");
        }

        return isSet;
    }

    public boolean configurePythonEnv() throws InterruptedException, IOException {

        if (messenger != null) {
            messenger.SendMessage("CDDD descriptors checking python environment.");
        }

        boolean isSet = communication.checkPythonEnv(getPythonEnv());

        if(!isSet) {
            if (messenger != null) {
                messenger.SendMessage("CDDD descriptors installing python environment.");
            }
            isSet = communication.configurePythonEnv(getPythonEnv());
            if (!isSet) {
                log.error("Error in set up python environment {}", getPythonEnv());
            }

            log.info("Python environment {} set up {}", getPythonEnv(), isSet ? "correctly": "failed");
        }

        return isSet;
    }

    public boolean removeCondaEnv() throws IOException, InterruptedException {
        return communication.removeCondaEnv(getCondaEnv());
    }

    public boolean removePythonEnv() throws IOException, InterruptedException {
        return communication.removePythonEnv(getPythonEnv());
    }

    public void removeResourceFolder() throws IOException {
        VegaFolders.remove(pathToVEGAFolder);
    }

    public String getFilePathOf(String smiles){
        return smilesFileMap.get(smiles);
    }

    /***
     * Writes a single CSV file holding the descriptors of several molecules, one row per molecule, in the order of
     * the given SMILES list. The per-molecule files produced by the CDDD script all share the same header, so the
     * combined file has exactly the format the model scripts already expect to read: concatenating them needs no
     * change to any Python script.
     * <p>
     * This is what allows a Python model to be executed in batch mode: instead of one descriptor file per molecule
     * (and therefore one Python process per molecule), the model receives one file with every molecule in it.
     *
     * The returned map is what lets the caller recognise the rows that come back: the CDDD script rewrites the SMILES
     * of each molecule in its own canonical form, so the model script echoes that form and not the SMILES this method
     * was given. Mapping one to the other here, where the file is written, is the only place where the two are known
     * together.
     *
     * @param smilesList the molecules to include, in the order their results are expected back
     * @param target the file to write
     * @return the SMILES written in the file, each mapped to the molecule of {@code smilesList} it belongs to. Two
     * molecules with the same canonical form keep only the first, so no SMILES is ever mapped to two molecules
     * @throws IOException if a descriptor file is missing or unreadable, which would silently misalign the rows
     */
    public Map<String, String> writeCombinedDescriptorFile(List<String> smilesList, Path target) throws IOException {

        boolean headerWritten = false;
        int smilesColumn = -1;
        Map<String, String> writtenSmiles = new LinkedHashMap<>();

        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            for (String smiles : smilesList) {
                String descriptorFile = getFilePathOf(smiles);
                if (descriptorFile == null) {
                    throw new IOException("No CDDD descriptor file for molecule '" + smiles
                            + "': cannot build the combined descriptor file");
                }

                List<String> lines = Files.readAllLines(Paths.get(descriptorFile), StandardCharsets.UTF_8);
                if (lines.size() < 2) {
                    throw new IOException("CDDD descriptor file " + descriptorFile + " of molecule '" + smiles
                            + "' has no data row");
                }

                if (!headerWritten) {
                    writer.write(lines.get(0));
                    writer.newLine();
                    headerWritten = true;
                    smilesColumn = columnIndexOf(lines.get(0), CDDD_SMILES_COLUMN);
                }

                // copy the data rows verbatim, so quoting and separators stay exactly as the CDDD script wrote them
                for (int i = 1; i < lines.size(); i++) {
                    writer.write(lines.get(i));
                    writer.newLine();
                    if (smilesColumn >= 0) {
                        String written = valueAt(lines.get(i), smilesColumn);
                        if (written != null) {
                            writtenSmiles.putIfAbsent(written, smiles);
                        }
                    }
                }
            }
        }

        log.info("Written combined descriptor file with {} molecules in {}", smilesList.size(), target);
        return writtenSmiles;
    }

    /**
     * @param header the header line of a CDDD descriptor file
     * @param column the column to look for
     * @return the index of the column, or -1 if the header does not have it
     */
    private static int columnIndexOf(String header, String column) {
        String[] names = header.split(",", -1);
        for (int i = 0; i < names.length; i++) {
            if (column.equalsIgnoreCase(unquote(names[i].trim()))) {
                return i;
            }
        }
        log.warn("No '{}' column in the CDDD descriptor file header: the rows of a batch execution will have to be "
                + "matched by position", column);
        return -1;
    }

    /**
     * @param line a data line of a CDDD descriptor file
     * @param index the column to read
     * @return the value of that column, or null if the line is shorter than expected
     */
    private static String valueAt(String line, int index) {
        String[] values = line.split(",", -1);
        return index < values.length ? unquote(values[index]) : null;
    }

    /** @param value a CSV value @return the value without its surrounding double quotes, if it has any */
    private static String unquote(String value) {
        if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    public void dispose() throws IOException {
        FileUtils.deleteDirectory(new File(descriptorDirectory));
        FileUtils.delete(new File(inputSmilesFileName));
    }

    public String getOutputDirectory() {
        return descriptorDirectory;
    }

    public boolean checkIfCdddFileIsValid(String smiles) {

        if (getFilePathOf(smiles) == null) {
            return false;
        }

        Scanner myReader = null;
        try {
            File f = new File(getFilePathOf(smiles));
            myReader = new Scanner(f, StandardCharsets.UTF_8.name());
            //skip the header
            myReader.nextLine();
            String[] parsedString = myReader.nextLine().split(",");
            if (parsedString[1] == null && !parsedString[1].trim().isEmpty()) {
                myReader.close();
                return false;
            }

        } catch (FileNotFoundException | ArrayIndexOutOfBoundsException ex) {
            return false;
        } finally {
            if(myReader != null)
                myReader.close();
        }

        return true;
    }

    private boolean checkIfThereIsCondaPackEnv(){
        // only checks that the resource exists, without opening a stream on it
        return getClass().getResource("/condapack-env/"+getPythonEnv()+".zip") != null;
    }
}
