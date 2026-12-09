package insilico.core.model.trainingset;

import java.nio.charset.StandardCharsets;
import insilico.core.alerts.AlertEncoding;
import insilico.core.alerts.iAlertBlock;
import insilico.core.exception.GenericFailureException;
import insilico.core.model.InsilicoModelOutput;
import insilico.core.model.iInsilicoModel;
import insilico.core.molecule.InsilicoMolecule;
import insilico.core.molecule.acf.ACFBuilder;
import insilico.core.molecule.acf.ACFItem;
import insilico.core.molecule.acf.ACFItemList;
import insilico.core.molecule.conversion.SmilesMolecule;
import insilico.core.similarity.SimilarityDescriptors;
import insilico.core.similarity.SimilarityDescriptorsBuilder;
import insilico.core.tools.utils.GeneralUtilities;
import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

//// This class is never used (apparently) and should be removed

/**
 * Needed by KNN models, it reads the dataset without calculating the model.
 * Also, reads predictions directly from given file.
 *
 * @author Alberto Manganaro <a.manganaro@kode-solutions.net>
 */
@Slf4j
@Deprecated
public class TrainingSetForKNNModels extends TrainingSet {

    // Frozen to the value the JVM computed before it was declared, so that the serialized training sets already
    // shipped inside the KNN models can still be read. Do not change it.
    private static final long serialVersionUID = -4416261289667565055L;

    private Boolean CalculateDescriptors;

    public TrainingSetForKNNModels() {
        super();
        CalculateDescriptors = false;
    }

    public void SetCalculateDescriptors(boolean status) {
        this.CalculateDescriptors = status;
    }

    /**
     * Build the training set, reading the data from the text file provided as parameter. Predicted values are read
     * from the 6th column of the file, the model is executed only when descriptors have to be stored (see
     * SetCalculateDescriptors).
     *
     * Any failure (missing file, malformed line, error on a molecule) is propagated as a GenericFailureException
     * that names the file and, when relevant, the line or the molecule: a training set that could not be fully
     * built must never be serialized.
     *
     * @param MolFilePath classpath location of the input text file
     * @param Model insilicoModel to be used
     * @param SAs alert block used to calculate the alerts of each molecule, null if not needed
     * @throws GenericFailureException if the file cannot be read or parsed, or the processing of a molecule fails
     */
    public void Build(String MolFilePath, iInsilicoModel Model, iAlertBlock SAs) throws GenericFailureException {

        // Info retrieved from model info object
        if (Model.getInfo().hasClassValues()) {
            this.ClassValues = (HashMap<Double, String>) Model.getInfo().getClassValues().clone();
            this.hasClassValues = true;
        }
        this.Units = Model.getInfo().getUnits();

        // Reads the molecule file
        // Format: it must contain 6 columns:
        // Id, CAS, SMILES, Status (Training/Test), Experimental value, Predicted value
        URL TsURL = getClass().getResource(MolFilePath);
        if (TsURL == null)
            throw new GenericFailureException("Training set file not found in the classpath: " + MolFilePath);

        // Read all non-empty lines once, keeping their line number for error messages
        List<String> lines = new ArrayList<>();
        List<Integer> lineNumbers = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                TsURL.openStream(), StandardCharsets.UTF_8))) {

            // First line: header
            String header = br.readLine();
            if (header == null)
                throw new GenericFailureException("Training set file is empty: " + MolFilePath);
            if (header.split("\t").length < 5)
                throw new GenericFailureException("Wrong number of fields in table header (" + MolFilePath + ")");

            String str;
            int lineNumber = 1;
            while ((str = br.readLine()) != null) {
                lineNumber++;
                str = GeneralUtilities.TrimString(str);
                if (str.isEmpty())
                    continue;
                lines.add(str);
                lineNumbers.add(lineNumber);
            }
        } catch (IOException e) {
            throw new GenericFailureException("Unable to read training set file " + MolFilePath, e);
        }

        // Get number of descriptors and init descriptors names
        DescriptorSize = Model.getDescriptorsSize();
        DescriptorName = Model.getDescriptorsNames();

        // Init objects
        MoleculesSize = lines.size();
        MoleculesTrainSize = 0;
        MoleculesTestSize = 0;
        Id = new int[MoleculesSize];
        CAS = new String[MoleculesSize];
        Status = new short[MoleculesSize];
        Experimental = new float[MoleculesSize];
        Prediction = new float[MoleculesSize];
        SMILES = new String[MoleculesSize];
        Alerts = new String[MoleculesSize];

        Descriptors = new float[MoleculesSize][DescriptorSize];
        DescriptorMin = new float[DescriptorSize];
        DescriptorMax = new float[DescriptorSize];

        // Parse each line
        for (int idx = 0; idx < MoleculesSize; idx++) {
            String[] parsedStr = lines.get(idx).split("\t");
            try {
                if (parsedStr.length < 6)
                    throw new IllegalArgumentException("expected at least 6 columns, found " + parsedStr.length);
                Id[idx] = Integer.parseInt(parsedStr[0]);
                CAS[idx] = insilico.core.molecule.conversion.CAS.NormalizeCAS(parsedStr[1]);
                SMILES[idx] = parsedStr[2];
                if (parsedStr[3].compareToIgnoreCase("Training") == 0) {
                    Status[idx] = MOLECULE_TRAINING;
                    MoleculesTrainSize++;
                } else if (parsedStr[3].compareToIgnoreCase("Test") == 0) {
                    Status[idx] = MOLECULE_TEST;
                    MoleculesTestSize++;
                } else
                    Status[idx] = MOLECULE_UNKNOWN_SET;
                Experimental[idx] = Float.parseFloat(parsedStr[4]);
                Prediction[idx] = Float.parseFloat(parsedStr[5]);
            } catch (RuntimeException e) {
                throw new GenericFailureException("Malformed line " + lineNumbers.get(idx)
                        + " in training set file " + MolFilePath + ": " + e.getMessage(), e);
            }
        }

        // Converts SMILES and calculates needed additional info
        SimDescriptors = new SimilarityDescriptors[MoleculesSize];
        ACFList = new ACFItemList();

        SimilarityDescriptorsBuilder SimDescEngine = new SimilarityDescriptorsBuilder();

        ACFBuilder AcfEngine = new ACFBuilder(1);
        AcfEngine.DoNotSplitRings = false;

        boolean DescMinMaxSet = false;

        for (int i = 0; i < MoleculesSize; i++) {

            try {

                InsilicoMolecule mol = SmilesMolecule.Convert(SMILES[i]);
                if (!mol.IsValid()) {
                    log.warn("Training set {}: molecule Id {} (line {}) has an invalid SMILES and is skipped: {}",
                            MolFilePath, Id[i], lineNumbers.get(i), SMILES[i]);
                    SimDescriptors[i] = null;
                    continue;
                }

                // Similarity objects
                SimDescriptors[i] = SimDescEngine.Calculate(mol);

                // Calculate and set descriptors only if the option is set
                // this is needed by Opera KNN models
                if (this.CalculateDescriptors) {

                    // Descriptors and alerts from model calculation
                    InsilicoModelOutput Res = Model.Execute(mol);

                    for (int d = 0; d < DescriptorSize; d++)
                        this.Descriptors[i][d] = (float) Model.GetDescriptor(d);
                    if (!DescMinMaxSet) {
                        for (int d = 0; d < DescriptorSize; d++) {
                            DescriptorMin[d] = this.Descriptors[i][d];
                            DescriptorMax[d] = this.Descriptors[i][d];
                        }
                        DescMinMaxSet = true;
                    } else {
                        for (int d = 0; d < DescriptorSize; d++) {
                            DescriptorMin[d] = Math.min(this.Descriptors[i][d], DescriptorMin[d]);
                            DescriptorMax[d] = Math.max(this.Descriptors[i][d], DescriptorMax[d]);
                        }
                    }
                }

                // SA (if available, directly from AlertBlock)
                if (SAs != null)
                    this.Alerts[i] = AlertEncoding.MergeAlertIds(SAs.Calculate(mol));

                // ACF are calculated only for training set molecules
                if (!(Status[i] == MOLECULE_TRAINING))
                    continue;

                ACFItemList CurACF = AcfEngine.CreateList(mol);

                for (ACFItem acf : CurACF.getList()) {
                    boolean ToBeAdded = true;
                    for (int z = 0; z < ACFList.size(); z++)
                        if (acf.getACF().compareTo(ACFList.get(z).getACF()) == 0) {
                            ACFList.get(z).setFrequency(ACFList.get(z).getFrequency() + 1);
                            ToBeAdded = false;
                            break;
                        }
                    if (ToBeAdded)
                        ACFList.AddItem(new ACFItem(acf.getACF(), 1));
                }

            } catch (OutOfMemoryError e) {
                throw e;
            } catch (Exception e) {
                throw new GenericFailureException("Unable to process molecule Id " + Id[i] + " (line "
                        + lineNumbers.get(i) + ", SMILES " + SMILES[i] + ") of training set " + MolFilePath
                        + ": " + e.getMessage(), e);
            }
        }
    }
}

