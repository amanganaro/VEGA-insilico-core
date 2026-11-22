package insilico.core.python;

import insilico.core.exception.PythonEnvironemntFailedException;
import insilico.core.exception.PythonModelResourceNotFoundException;
import insilico.core.tools.utils.FileUtilities;
import insilico.core.tools.utils.GeneralUtilities;
import insilico.core.tools.utils.HTTPUtils;
import insilico.core.tools.utils.VegaFolders;
import insilico.core.tools.utils.VegaFolders.VegaFolder;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.SystemUtils;

import java.io.*;
import java.net.ConnectException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static insilico.core.tools.utils.GeneralUtilities.executeCommandLine;

/**
 * Some consideration about the choices made in this class:
 * The conda scripts are run by a process builder where the command are passed both as single string and as a string
 * list. The single string is already formatted while the list is not necessary to format it because the process builder
 * formats it by itself. This is encouraged, but I found that the parameters are not recognized as parameters but like
 * the command continuing.
 * Hence, where there are some command parameters, I used the single string.
 * In the first betas I used the activate.bat to add automatically all the paths needed to conda to execute all the scripts;
 * Unfortunately as now, conda does not support the path with space within, that on Windows is pretty common (so much so
 * also the user folder can have space).
 * The workaround used is to use the base script that uses conda when execute the commands, conda-script.py file followed
 * by the conda command parameter, indeed conda accept tos become conda-script.py accept tos.
 * Also for this workaround, there was a problem, to activate the conda environment I have to put the environment variables
 * that conda put automatically with the activate.bat script. This is made only when there is the activation of a conda
 * environment
 * */
@Slf4j
public class Communication {

    @Setter
    private Map<String, String> additionalEnvVariables;
    private final Path condaInstallationPath = VegaFolders.get(VegaFolder.CONDA);
    private final Path pythonOfcondaPath = condaInstallationPath.resolve("python.exe");
    private final Path condaScriptPath = condaInstallationPath.resolve("Scripts").resolve("conda-script.py");
    private final Path vegaInstallationPath = VegaFolders.root();
    @Setter
    private static boolean USE_CUSTOM_CONDA = true;

    public Communication() throws IOException {
        additionalEnvVariables = new HashMap<>();
        VegaFolders.ensure(vegaInstallationPath);
    }

    /**
     * @param env name of an environment extracted from a conda-pack archive
     * @return its Python interpreter: {@code python.exe} on Windows, {@code bin/python} elsewhere
     */
    private static Path pythonExecutable(String env) {
        Path envPath = VegaFolders.pythonEnv(env);
        return SystemUtils.IS_OS_WINDOWS ? envPath.resolve("python.exe") : envPath.resolve("bin").resolve("python");
    }

    /**
     * execute a python script in a specific conda environment
     * @return
     */
    public boolean executeScriptInCondaEnv(String env, String scriptName, String... params) throws IOException, InterruptedException {
        log.info("Executing script {} in conda env {}.", scriptName, env);
        String p = String.join(" ", params);
        boolean result = false;

        if(SystemUtils.IS_OS_WINDOWS){

            Path condaEnvPath = VegaFolders.condaEnv(env);
            additionalEnvVariables.put("CONDA_PREFIX", condaEnvPath.toString());
            additionalEnvVariables.put("PATH", condaEnvPath.resolve("Library").resolve("bin").toString());
            additionalEnvVariables.put("CONDA_DEFAULT_ENV", env);
            result = GeneralUtilities.executeCommandLine(additionalEnvVariables,
                    (USE_CUSTOM_CONDA ? "\"" + condaEnvPath.resolve("python.exe") + "\" "
                            : ("conda activate " + env + " && python ")) +
                            "\""+scriptName + "\" " + p);

        }else {
            result = GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c",
                    (USE_CUSTOM_CONDA ? "source \""+condaInstallationPath.toAbsolutePath().toString()+"/bin/activate\"" +
                                        " && " : "") +
                            "conda activate " + env +" && python \"" + scriptName + "\" " + p);
        }
        return result;
    }

    public boolean executeScriptInPythonEnv(String env, String scriptName, String... params) throws IOException, InterruptedException {
        log.info("Executing script {} in python env {}.", scriptName, env);
        String p = String.join(" ", params);
        boolean result = false;

        String pythonPath = pythonExecutable(env).toString();
        if(SystemUtils.IS_OS_WINDOWS){
            result = GeneralUtilities.executeCommandLine(null, "cmd.exe", "/c",
                    "\"" + pythonPath + "\" \"" + scriptName + "\" " + p);

        }else {
            result = GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c",
                    pythonPath +" \"" + scriptName + "\" " + p);
        }
        return result;
    }

    /***
     * Method to execute a script into a python environment. These environment must be found under user/vega/python folder
     * The environment is specified by the envName, equals to the name of the folder where python is.
     * This is suitable to execute commands that do not need of shell feature such as &&, || and similar.
     *
     * @param env = Name of the folder within the python to execute (under user/vega/python folder)
     * @param scriptName = path of the script to be executed
     * @param params = list of parameters passed to script
     * @return
     * @throws IOException
     * @throws InterruptedException
     */
    public boolean executePureCommandInPythonEnv(String env, String scriptName, String... params) throws IOException, InterruptedException {
        log.info("Executing script {} in python env {}.", scriptName, env);

        List<String> command = new ArrayList<>();
        command.add(pythonExecutable(env).toString());
        command.add(scriptName);
        Collections.addAll(command, params);

        return GeneralUtilities.executeCommandLine(null, command);
    }

    public boolean checkCondaEnv(String envName) throws IOException, InterruptedException {
        log.info("Check conda env {}.", envName);
        boolean result=false;

        if(SystemUtils.IS_OS_WINDOWS){
            String cmd;
            if (USE_CUSTOM_CONDA) {
                cmd = "\""+pythonOfcondaPath.toAbsolutePath().toString()+"\" " +
                        "\""+condaScriptPath.toAbsolutePath().toString()+"\"";
            }else{
                cmd = "conda";
            }
            cmd += " env list";

            result = GeneralUtilities.executeCommandLineAndCheckResult(null, envName,
                    "cmd.exe", "/c", cmd);
        }else {
            result = GeneralUtilities.executeCommandLineAndCheckResult(null, envName,
                    "bash", "--login", "-c",
                    (USE_CUSTOM_CONDA ? "source " + "\"" +condaInstallationPath.toAbsolutePath().toString()
                                        +"/bin/activate" + "\"" +" && " : "") +
                            "conda env list");
        }
        return result;
    }

    public boolean checkPythonEnv(String envName) throws IOException, InterruptedException {
        log.info("Check python env {}.", envName);
        boolean result=false;

        String pythonPath = pythonExecutable(envName).toString();
        if(SystemUtils.IS_OS_WINDOWS){
            String cmd = "\""+pythonPath+"\" --version" ;
            result = GeneralUtilities.executeCommandLine(null,"cmd.exe", "/c", cmd);
        }else {
            String cmd = pythonPath + " --version" ;
            result = GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c", cmd);
        }
        return result;
    }

    public boolean configureCondaEnv(String envName, Path pathToEnvFile) throws InterruptedException, IOException {
        log.info("Start setting conda env {}.", envName);
        boolean isSet=false;
        boolean temp;
        if(SystemUtils.IS_OS_WINDOWS){

            String cmd;
            if (USE_CUSTOM_CONDA) {
                cmd = "\""+pythonOfcondaPath.toAbsolutePath().toString()+"\" " +
                        "\""+condaScriptPath.toAbsolutePath().toString()+"\"";
            }else{
                cmd = "conda";
            }
            cmd += " env create  --quiet --file \""+ pathToEnvFile.toAbsolutePath().toString()+"\"";
            temp = GeneralUtilities.executeCommandLine(null, cmd);

        }else {
            temp= GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c",
                    (USE_CUSTOM_CONDA ? "source " + "\"" + condaInstallationPath.toAbsolutePath().toString()
                                        +"/bin/activate\"" + " && " : "") +
                            "conda env create  --quiet --file \"" + pathToEnvFile.toString()+"\"");
        }
        if(temp){
            isSet=checkCondaEnv(envName);
            log.info("Finished to set conda environment.");
        }else{
            log.error("Conda environment {} failed to be set", envName);
        }
        log.info("{} setting conda env {}.", isSet ? "Finish correctly" : "Failed", envName);
        return isSet;
    }

    public boolean configurePythonEnv(String envName) throws PythonEnvironemntFailedException {
        log.info("Start setting python env {}.", envName);
        boolean isSet=false;

        Path envPath = VegaFolders.pythonEnv(envName);

        try {
            try {

                File zipFile;
                String httpUrl;

                if(SystemUtils.IS_OS_WINDOWS){

                    String resourceFileZip = envName+".zip";

                    InputStream is = getClass().getResourceAsStream("/condapack-env/"+resourceFileZip);
                    if (is == null) {
                        log.error("File {} not found", resourceFileZip);
                        throw new PythonModelResourceNotFoundException("File " + resourceFileZip + " in resource folder not found");
                    }

                    // extract the file form resource jar to a temporary file zip
                    // then from that temporary file extract the files
                    zipFile = File.createTempFile("insilico-model-", ".zip");
                    zipFile.deleteOnExit();
                    try(
                            InputStream in = is;
                            OutputStream out = new FileOutputStream(zipFile)
                    ){
                        in.transferTo(out);
                    }

                }
                else {
                    if(SystemUtils.IS_OS_MAC){
                        httpUrl = "";
                    }
                    else{
                        httpUrl = "https://amcc.it/vega/" + envName + "_linux.zip";
                    }

                    log.info("Start to download the zip file for {} environment.", envName);

                    zipFile = File.createTempFile(envName, ".zip");
                    zipFile.deleteOnExit();

                    HTTPUtils.downloadFile(httpUrl, zipFile.getAbsolutePath());

                    log.info("Finish to download the zip file.");
                }

                log.info("Start to extract the file from zip file.");
                FileUtilities.extractFilesFromZip(zipFile.getAbsolutePath(), envPath.toString());
                log.info("Extracted all necessary file from zip file.");

            } catch (ConnectException ex) {
                log.error("Url of the environment {} is unreachable", envName);
                throw new PythonEnvironemntFailedException(ex.getMessage());
            }

            log.info("Start to unpack the {} environment.", envName);

            if (SystemUtils.IS_OS_WINDOWS) {

                String cmd = envPath.resolve("Scripts").resolve("conda-unpack.exe").toString();
                isSet = GeneralUtilities.executeCommandLine(null, "cmd.exe", "/c", cmd);

            } else {
                String cmd = envPath.resolve("bin").resolve("conda-unpack").toString();
                isSet = GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c", cmd);
            }

            log.info("Unpacked the {} environment.", envName);

            if (isSet) {
                isSet = checkPythonEnv(envName);
            }
        }
        catch(InterruptedException | IOException ex){
            log.error(ex.getMessage());
            throw new PythonEnvironemntFailedException(ex.getMessage());
        }

        log.info("{} setting python env {}.", isSet ? "Finish correctly" : "Failed", envName);
        return isSet;
    }

    public boolean removeCondaEnv(String condaEnv) throws IOException, InterruptedException {
        boolean result = false;
        log.info("Removing conda env {}.", condaEnv);
        if(SystemUtils.IS_OS_WINDOWS){

            String cmd;
            if (USE_CUSTOM_CONDA) {
                cmd = "\""+pythonOfcondaPath.toAbsolutePath().toString()+"\" " +
                        "\""+condaScriptPath.toAbsolutePath().toString()+"\"";
            }else{
                cmd = "conda";
            }
            cmd += " env remove --n " + condaEnv + " --yes";
            result = GeneralUtilities.executeCommandLine(null, "cmd.exe", "/c", cmd);

        }else{
            result = GeneralUtilities.executeCommandLine(null, "bash", "--login", "-c",
                    (USE_CUSTOM_CONDA ? "source " + "\"" + condaInstallationPath.toAbsolutePath().toString()
                                        +"/bin/activate" + "\"" + " && " : "") +
                            "conda env remove -n " + condaEnv + " --yes");
        }
        log.info("{} in removing conda env {}.", result ? "Success" : "Error" , condaEnv);
        return result;
    }

    public boolean removePythonEnv(String condaEnv) throws IOException, InterruptedException {
        log.info("Removing python env {}.", condaEnv);
        VegaFolders.remove(VegaFolders.pythonEnv(condaEnv));
        log.info("Removed python env {}.", condaEnv);
        return true;
    }


    public boolean checkPythonEnvsFolder(){
        return Files.exists(VegaFolders.get(VegaFolder.PYTHON_ENVS));
    }


    public boolean checkConda() throws IOException, InterruptedException {
        boolean result = false;

        if(SystemUtils.IS_OS_WINDOWS){
            result=executeCommandLine(null, "cmd.exe", "/c",
                    "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\python.exe\" " +
                            "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\Scripts\\conda-script.py\" --version");
        }else {
            result = executeCommandLine(null, "bash", "-c",
                    "source " + "\"" + condaInstallationPath.toAbsolutePath().toString()+"/bin/activate" + "\""+
                            " && conda --version");
        }
        return result;
    }

    public boolean installConda() throws IOException, InterruptedException {
        boolean result = false;

        if(SystemUtils.IS_OS_WINDOWS){

            String pathToMiniconda = Paths.get(vegaInstallationPath.toString(), "miniconda.exe").toAbsolutePath().toString();
            result = executeCommandLine(null,"cmd.exe", "/c", "curl --version");
            if(result)
                result = executeCommandLine(null,"cmd.exe", "/c",
                        "curl --ssl-revoke-best-effort https://repo.anaconda.com/miniconda/Miniconda3-py39_25.5.1-1-Windows-x86_64.exe -o "+
                                "\"" + pathToMiniconda + "\"");
            else
                result = executeCommandLine(null,"cmd.exe", "/c",
                        "wget https://repo.anaconda.com/miniconda/Miniconda3-py39_25.5.1-1-Windows-x86_64.exe -O "+
                                "\"" + pathToMiniconda + "\"");
            if(result){
                result = executeCommandLine( null,"cmd.exe", "/c", "start /wait \"\" " +
                        "\"" + pathToMiniconda + "\"" + " /InstallationType=JustMe /AddToPath=0 /RegisterPython=0 /S /D=" +
                        //here the quotes has not to be inserted as conda /D parameter works without them. Even there are spaces in path
                        condaInstallationPath.toAbsolutePath().toString());
                if(result){
                    result = executeCommandLine(null, "cmd.exe", "/c", "del " + "\""+pathToMiniconda+"\"");
                    if(result){
                        result=executeCommandLine(null, "cmd.exe", "/c",
                                "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\python.exe\" " +
                                        "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\Scripts\\conda-script.py\" tos accept");
                    }
                }
            }
            else{
                // if there was a problem with download, hence delete the conda folder
                VegaFolders.remove(VegaFolder.CONDA);
            }
        }else if(SystemUtils.IS_OS_LINUX || SystemUtils.IS_OS_MAC){
            String installerUrl = SystemUtils.IS_OS_LINUX
                    ? "https://github.com/conda-forge/miniforge/releases/download/26.3.2-2/Miniforge3-26.3.2-2-Linux-x86_64.sh"
                    : "https://github.com/conda-forge/miniforge/releases/download/26.3.2-2/Miniforge3-26.3.2-2-MacOSX-x86_64.sh";
            // -f (force) was used only on Linux: kept as it was
            String installerOptions = SystemUtils.IS_OS_LINUX ? "-b -f -p " : "-b -p ";
            String installer = "\"" + vegaInstallationPath.resolve("miniconda.sh") + "\"";
            String condaFolder = "\"" + condaInstallationPath + "\"";

            result = executeCommandLine(null,"bash", "-c", "mkdir -p \"" + vegaInstallationPath + "\"");
            if(result){
                result = executeCommandLine(null, "bash", "-c", "curl --version");
                if(result)
                    result = executeCommandLine(null,"bash", "-c",
                            "curl --ssl-revoke-best-effort " + installerUrl + " -o " + installer +
                                    " && chmod +x " + installer);
                else
                    result = executeCommandLine(null,"bash", "-c",
                            "wget " + installerUrl + " -O " + installer + " && chmod +x " + installer);
                if(result){
                    result = executeCommandLine(null, "bash","-c", installer + " " + installerOptions + condaFolder);
                    if(result) {
                        result = executeCommandLine(null, "bash", "-c", "rm " + installer);
                        if(result){
                            result = executeCommandLine(null, "bash", "-c",
                                    "source \"" + condaInstallationPath + "/bin/activate\" && conda tos accept");
                        }
                    }
                }
                else{
                    // if there was a problem with download, hence delete the conda folder
                    VegaFolders.remove(VegaFolder.CONDA);
                }
            }
        }

        return result;
    }

    public void cleanConda() throws IOException, InterruptedException {

        if(SystemUtils.IS_OS_WINDOWS){
            Path p = Paths.get(condaInstallationPath.toAbsolutePath().toString(), "pkgs");
            if(!FileUtils.isEmptyDirectory(new File(p.toString()))){
                FileUtils.cleanDirectory(new File(p.toString()));
            }

            executeCommandLine(null, "cmd.exe", "/c",
                    "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\python.exe\" " +
                            "\"" + condaInstallationPath.toAbsolutePath().toString()+"\\Scripts\\conda-script.py\" clean --all --yes");

            executeCommandLine(null,"cmd.exe", "/c", "del /s /q "+
                    "\"" + condaInstallationPath.toAbsolutePath().toString() +"\\*.a"+"\"");
            executeCommandLine(null,"cmd.exe", "/c", "del /s /q " +
                    "\""+condaInstallationPath.toAbsolutePath().toString() +"\\*.js.map"+"\"");

        }else{
            executeCommandLine(null, "bash", "-c",
                    "source " + "\"" + condaInstallationPath.toAbsolutePath().toString()
                            + "/bin/activate" + "\"" +
                            " && conda clean --all --yes");
        }
    }

    public boolean removeCondaInstallation() throws IOException, InterruptedException {
        boolean result;
        if(SystemUtils.IS_OS_WINDOWS)
            result = executeCommandLine(null, "cmd.exe", "/c",
                    "start /wait \"\" " + "\"" + condaInstallationPath.toAbsolutePath().toString()
                            + "\\Uninstall-Miniconda3.exe" + "\"" + " /S");
        else
            result = executeCommandLine(null, "bash", "-c",
                    "rm -rf " + "\"" + condaInstallationPath.toAbsolutePath().toString() + "\"");

        return result;
    }
}