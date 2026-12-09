package insilico.core.model.trainingset;

import java.nio.charset.StandardCharsets;
import insilico.core.alerts.AlertEncoding;
import insilico.core.constant.InsilicoConstants;
import insilico.core.exception.GenericFailureException;
import insilico.core.localization.StringSelectorCore;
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
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import java.io.*;
import java.net.URL;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

@Slf4j
@Data
public class TrainingSet implements Serializable, iTrainingSet {

    private static final long serialVersionUID = 1L;

    public static final short MOLECULE_UNKNOWN_SET = -1;
    public static final short MOLECULE_TRAINING =1;
    public static final short MOLECULE_TEST =2;

    protected String UnitConversion;

    public int MoleculesSize;
    public int MoleculesTrainSize;
    public int MoleculesTestSize;
    public int[] Id;
    public String[] CAS;
    public short[] Status;
    public String[] SMILES;
    public float[] Experimental;
    public float[] Prediction;
    public float[] MW;
    public int DescriptorSize;
    public String[] DescriptorName;
    public float[] DescriptorMin;
    public float[] DescriptorMax;
    public float[][] Descriptors;



    public String Units;

    public SimilarityDescriptors[] SimDescriptors;
    public String[] Alerts;
    public ACFItemList ACFList;

    public boolean hasClassValues;
    public HashMap<Double, String> ClassValues;

    public final DecimalFormat Format;


    // Constructor
    public TrainingSet () {

        DecimalFormatSymbols InternationalSymbols =
                new DecimalFormatSymbols();
        InternationalSymbols.setDecimalSeparator('.');
        Format = new DecimalFormat("0.###", InternationalSymbols);

        MoleculesSize = 0;
        MoleculesTrainSize = 0;
        MoleculesTestSize = 0;
        Id = null;
        CAS = null;
        Status = null;
        SMILES = null;
        UnitConversion = null;
        Experimental = null;
        Prediction = null;
        MW = null;
        DescriptorSize = 0;
        DescriptorName = null;
        DescriptorMin = null;
        DescriptorMax = null;
        Units = null;
        SimDescriptors = null;
        Alerts = null;
        ACFList = null;
        hasClassValues = false;
        ClassValues = null;
    }

    // Getters and setters, Interface Methods
    @Override
    public int getMoleculesSize() {
        return MoleculesSize;
    }

    @Override
    public int getMoleculesTrainSize() {
        return MoleculesTrainSize;
    }

    @Override
    public int getMoleculesTestSize() {
        return MoleculesTestSize;
    }

    public String getUnitConversion() {
        return UnitConversion;
    }

    public boolean hasUnitConversion() {
        return UnitConversion != null;
    }

    @Override
    public int getId(int Index) throws GenericFailureException {
        if((Id == null) || (Index < 0) || (Index >= Id.length)){
            String message = StringSelectorCore.getString("trainingset_id_null");
            log.error(message);
            throw new GenericFailureException(message);
        }
        return Id[Index];
    }

    @Override
    public String getCAS(int Index) throws GenericFailureException {
        if ((CAS == null) || (Index < 0) || (Index >= CAS.length)) {
            String message = StringSelectorCore.getString("trainingset_cas_null");
            log.error(message);
            throw new GenericFailureException(message);
        }
        return CAS[Index];
    }

//    @Override
    public String getSMILES(int Index) throws GenericFailureException {
        if ((SMILES == null) || (Index < 0) || (Index >= SMILES.length)) {
            String message = StringSelectorCore.getString("trainingset_smiles_null");
            log.error(message);
            throw new GenericFailureException(message);
        }
        return SMILES[Index];
    }

    public List<String> GetSmilesAsList() {
        return new ArrayList<>(Arrays.asList(this.SMILES));
    }

    public String[] GetSmilesArray(){
        return this.SMILES;
    }

    @Override
    public short getMoleculeSet(int Index) throws GenericFailureException {
        if ((Status == null) || (Index < 0) || (Index >= Status.length)) {
            String message = StringSelectorCore.getString("trainingset_status_null");
            log.error(message);
            throw new GenericFailureException(message);
        }
        return Status[Index];
    }

    @Override
    public double getExperimentalValue(int Index) throws GenericFailureException {
        if ((Experimental == null) || (Index < 0) || (Index >= Experimental.length)) {
            log.error(StringSelectorCore.getString("trainingset_experimental_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_experimental_null"));
        }
        return Experimental[Index];
    }

    public float[] getExperimentalAsArray(){
        return this.Experimental;
    }


    @Override
    public String getExperimentalValueFormatted(int Index) throws GenericFailureException {
        if ((Experimental == null) || (Index < 0) || (Index >= Experimental.length)) {
            log.error(StringSelectorCore.getString("trainingset_experimental_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_experimental_null"));
        }

        double val = getExperimentalValue(Index);
        return (FormatValue(val));
    }

    @Override
    public double getPredictedValue(int Index) throws GenericFailureException {
        if ((Prediction == null) || (Index < 0) || (Index >= Prediction.length)) {
            log.error(StringSelectorCore.getString("trainingset_prediction_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_prediction_null"));
        }
        return Prediction[Index];
    }

    @Override
    public String getPredictedValueFormatted(int Index) throws GenericFailureException {
        if ((Prediction == null) || (Index < 0) || (Index >= Prediction.length)) {
            log.error(StringSelectorCore.getString("trainingset_prediction_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_prediction_null"));
        }

        double val = getPredictedValue(Index);
        return (FormatValue(val));
    }

    @Override
    public double getMolecularWeight(int Index) throws GenericFailureException {
        if ((MW == null) || (Index < 0) || (Index >= MW.length)) {
            log.error(StringSelectorCore.getString("trainingset_mw_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_mw_null"));
        }

        return MW[Index];
    }

    @Override
    public int getDescriptorSize() {
        return DescriptorSize;
    }

    @Override
    public String GetDescriptorName(int Index) throws GenericFailureException {
        if ((Index<0)||(Index>(DescriptorName.length-1)))
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_array_out_bounds"));
        return DescriptorName[Index];
    }

    @Override
    public double getDescriptorMax(int Index) throws GenericFailureException {
        if ((DescriptorMax == null) || (Index < 0) || (Index >= DescriptorMax.length)) {
            log.error(StringSelectorCore.getString("trainingset_descmax_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_descmax_null"));
        }
        return DescriptorMax[Index];
    }

    @Override
    public double getDescriptorMin(int Index) throws GenericFailureException {
        if ((DescriptorMin == null) || (Index < 0) || (Index >= DescriptorMin.length)) {
            log.error(StringSelectorCore.getString("trainingset_descmin_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_descmin_null"));
        }
        return DescriptorMin[Index];
    }

    @Override
    public double getDescriptor(int MolIndex, int DescriptorIndex) throws GenericFailureException {
        if ((Descriptors == null) || (MolIndex < 0) || (MolIndex >= Descriptors.length) ||
                (DescriptorIndex < 0) || (DescriptorIndex >= Descriptors[0].length)) {
            log.error(StringSelectorCore.getString("trainingset_descriptors_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_descriptors_null"));
        }
        return Descriptors[MolIndex][DescriptorIndex];
    }

    @Override
    public SimilarityDescriptors getSimilarityDescriptor(int Index) throws GenericFailureException {
        if ((SimDescriptors == null) || (Index < 0) || (Index >= SimDescriptors.length)) {
            log.error(StringSelectorCore.getString("trainingset_simdesc_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_simdesc_null"));
        }
        return SimDescriptors[Index];
    }

    @Override
    public String getAlerts(int Index) throws GenericFailureException {
        if ((Alerts == null) || (Index < 0) || (Index >= Alerts.length)) {
            log.error(StringSelectorCore.getString("trainingset_alerts_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_alerts_null"));
        }
        return Alerts[Index];
    }

    @Override
    public ACFItemList getACF() throws GenericFailureException {
        if (ACFList == null) {
            log.error(StringSelectorCore.getString("trainingset_acf_null"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_acf_null"));
        }
        return ACFList;
    }

    @Override
    public String getClassLabel(double Value) throws GenericFailureException {
        if (!hasClassValues) {
            log.error(StringSelectorCore.getString("trainingset_class_values_error"));
            throw new GenericFailureException(StringSelectorCore.getString("trainingset_class_values_error"));
        }
//        int value_to_check = ;
        if (!ClassValues.containsKey(Value)) {
            log.error(String.format(StringSelectorCore.getString("trainingset_class_label_error"), Value));
            throw new GenericFailureException(String.format(StringSelectorCore.getString("trainingset_class_label_error"), Value));
        }
        return ClassValues.get(Value);
    }

    @Override
    public String getUnits() {
        return Units;
    }

    @Override
    public boolean hasUnits() {
        return (Units != null);
    }

    @Override
    public String FormatValue(double value) {
        if (value == InsilicoConstants.MISSING_VALUE)
            return "-";
        else {
            if (hasClassValues)
                try {
                    return getClassLabel(value);
                } catch (GenericFailureException e) {
                    log.error(String.format(StringSelectorCore.getString("trainingset_format_value_error"), value));
                    return "-";
                }
            else
                return Format.format(value);
        }
    }


    /**
     * Overload of the Build() method, to be used for normal models (predicted values are calculated directly
     * inside the method), while for KNN models the full method with the PredictionFromTxt parameter should be used.
     *
     * @param molFilePath classpath location of the input text file
     * @param Model insilicoModel to be used
     * @throws GenericFailureException if the file cannot be read or parsed, or the model fails on a molecule
     */
    public void Build(String molFilePath, iInsilicoModel Model) throws GenericFailureException {
        Build(molFilePath, Model, false, false);
    }


    public void Build(String molFilePath, iInsilicoModel Model, boolean PredictionFromTxt, boolean CalculateDescriptors)
            throws GenericFailureException {
        Build(molFilePath, Model, PredictionFromTxt, CalculateDescriptors, true);
    }


    /**
     * Build the training set, reading the data from the text file provided as parameter.
     *
     * PredictionFromTxt parameter should be set to true for models that can not directly calculate predictions
     * on their own training set (for now, this is true just for KNN models).
     *
     * Any failure (missing file, malformed line, error of the model on a molecule) is propagated as a
     * GenericFailureException that names the file and, when relevant, the line or the molecule: a training set
     * that could not be fully built must never be serialized.
     *
     * @param molFilePath classpath location of the input text file
     * @param Model insilicoModel to be used
     * @param PredictionFromTxt true if predicted values are found in the text file, otherwise they are calculated
     * @param CalculateDescriptors true to store the descriptors of each molecule in the training set
     * @throws GenericFailureException if the file cannot be read or parsed, or the model fails on a molecule
     */
    public void Build(String molFilePath, iInsilicoModel Model, boolean PredictionFromTxt, boolean CalculateDescriptors,
                      boolean CalculatePredictions)
            throws GenericFailureException {

        if (Model.getInfo().hasClassValues()) {
            this.ClassValues = Model.getInfo().getClassValues();
            this.hasClassValues = true;
        }

        if (Model.getInfo().hasConversion())
            this.UnitConversion = Model.getInfo().getConversion();

        // Read molecule format - 5 columns: Id, CAS, SMILES, Status (Training/Test), Experimental Value
        // Additionally, a 6th column can be present with the already calculated predicted value
        URL tsURL = getClass().getResource(molFilePath);
        if (tsURL == null)
            throw new GenericFailureException("Training set file not found in the classpath: " + molFilePath);

        // Read all non-empty lines once, keeping their line number for error messages
        List<String> lines = new ArrayList<>();
        List<Integer> lineNumbers = new ArrayList<>();
        try (BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(
                tsURL.openStream(), StandardCharsets.UTF_8))) {

            // Check the header
            String header = bufferedReader.readLine();
            if (header == null)
                throw new GenericFailureException("Training set file is empty: " + molFilePath);
            if (header.split("\t").length < 5)
                throw new GenericFailureException(StringSelectorCore.getString("trainingset_header_error")
                        + " (" + molFilePath + ")");

            String string;
            int lineNumber = 1;
            while ((string = bufferedReader.readLine()) != null) {
                lineNumber++;
                string = GeneralUtilities.TrimString(string);
                if (string.isEmpty())
                    continue;
                lines.add(string);
                lineNumbers.add(lineNumber);
            }
        } catch (IOException e) {
            throw new GenericFailureException("Unable to read training set file " + molFilePath, e);
        }

        // Number of descriptors, initialization of descriptors names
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
        DescriptorMin = new float[DescriptorSize];
        DescriptorMax = new float[DescriptorSize];
        if (CalculateDescriptors)
            Descriptors = new float[MoleculesSize][DescriptorSize];

        // Parse each line
        int minColumns = PredictionFromTxt ? 6 : 5;
        for (int index = 0; index < MoleculesSize; index++) {
            String[] parsedString = lines.get(index).split("\t");
            try {
                if (parsedString.length < minColumns)
                    throw new IllegalArgumentException("expected at least " + minColumns + " columns, found "
                            + parsedString.length);
                Id[index] = Integer.parseInt(parsedString[0]);
                CAS[index] = insilico.core.molecule.conversion.CAS.NormalizeCAS(parsedString[1]);
                SMILES[index] = parsedString[2];
                if (parsedString[3].compareToIgnoreCase("Training") == 0) {
                    Status[index] = MOLECULE_TRAINING;
                    MoleculesTrainSize++;
                } else if (parsedString[3].compareToIgnoreCase("Test") == 0) {
                    Status[index] = MOLECULE_TEST;
                    MoleculesTestSize++;
                } else
                    Status[index] = MOLECULE_UNKNOWN_SET;
                Experimental[index] = Float.parseFloat(parsedString[4]);
                if (PredictionFromTxt)
                    Prediction[index] = Float.parseFloat(parsedString[5]);
            } catch (RuntimeException e) {
                throw new GenericFailureException("Malformed line " + lineNumbers.get(index)
                        + " in training set file " + molFilePath + ": " + e.getMessage(), e);
            }
        }

        // Smiles conversion, additional info
        SimDescriptors = new SimilarityDescriptors[MoleculesSize];
        MW = new float[MoleculesSize];
        ACFList = new ACFItemList();

        SimilarityDescriptorsBuilder similarityDescriptorsBuilder = new SimilarityDescriptorsBuilder();

        ACFBuilder acfBuilder = new ACFBuilder(1);
        acfBuilder.DoNotSplitRings = false;

        boolean descMinMaxSet = false;

        for (int i = 0; i < MoleculesSize; i++) {

            // init alerts (otherwise are null if prediction step is skipped)
            this.Alerts[i] = "";

            try {

                InsilicoMolecule mol = SmilesMolecule.Convert(SMILES[i]);
                if (!mol.IsValid()) {
                    log.warn("Training set {}: molecule Id {} (line {}) has an invalid SMILES and is skipped: {}",
                            molFilePath, Id[i], lineNumbers.get(i), SMILES[i]);
                    SimDescriptors[i] = null;
                    continue;
                }

                // Similarity objects
                SimDescriptors[i] = similarityDescriptorsBuilder.Calculate(mol);

                MW[i] = (float) mol.GetMolecularWeight();

                if (CalculatePredictions) {

                    InsilicoModelOutput Res = Model.Execute(mol);

                    if (DescriptorSize > 0) {

                        if (CalculateDescriptors) {
                            for (int d = 0; d < DescriptorSize; d++)
                                this.Descriptors[i][d] = (float) Model.GetDescriptor(d);
                        }

                        float[] Descriptors = new float[DescriptorSize];
                        for (int d = 0; d < DescriptorSize; d++)
                            Descriptors[d] = (float) Model.GetDescriptor(d);
                        if (!descMinMaxSet) {
                            for (int d = 0; d < DescriptorSize; d++) {
                                DescriptorMin[d] = Descriptors[d];
                                DescriptorMax[d] = Descriptors[d];
                            }
                            descMinMaxSet = true;
                        } else {
                            for (int d = 0; d < DescriptorSize; d++) {
                                DescriptorMin[d] = Math.min(Descriptors[d], DescriptorMin[d]);
                                DescriptorMax[d] = Math.max(Descriptors[d], DescriptorMax[d]);
                            }
                        }
                    }

                    this.Alerts[i] = AlertEncoding.MergeAlertIds(Model.GetCalculatedAlert());

                    // prediction from calculation
                    if (!PredictionFromTxt)
                        this.Prediction[i] = (float) Res.getMainResultValue();
                }

                // ACF are calculated only for training set molecules
                if (!(Status[i] == MOLECULE_TRAINING))
                    continue;

                ACFItemList CurACF = acfBuilder.CreateList(mol);

                for (ACFItem acf : CurACF.getList()) {
                    boolean ToBeAdded = true;
                    for (int z = 0; z < ACFList.size(); z++)
                        if (acf.getACF().compareTo(ACFList.get(z).getACF()) == 0) {
                            int fr = ACFList.get(z).getFrequency() + 1;
                            ACFList.get(z).setFrequency(fr);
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
                        + lineNumbers.get(i) + ", SMILES " + SMILES[i] + ") of training set " + molFilePath
                        + ": " + e.getMessage(), e);
            }
        }

    }


    public void Print(PrintWriter Out, boolean IncludeAllInfo) {

        String Units = "";
        if (hasUnits())
            Units = " [" + getUnits() + "]";

        StringBuilder headers = new StringBuilder(String.format(StringSelectorCore.getString("trainingset_header_print"), "\t", "\t", "\t", "\t", Units, "\t", Units));
        if (IncludeAllInfo) {
            headers.append("\tAlerts");
            for (int d=0; d<this.DescriptorSize; d++)
                headers.append("\t").append(this.DescriptorName[d]);
        }
        Out.println(headers);

        for (int i=0; i<this.MoleculesSize; i++) {
            String s = Integer.toString(this.Id[i]);
            s += "\t" + this.CAS[i];
            s += "\t" + this.SMILES[i];
            s += "\t" + (this.Status[i]==MOLECULE_TRAINING?"Training":(this.Status[i]==MOLECULE_TEST?"Test":"unknown"));

            String Exp = "\t" + this.Experimental[i];
            if (hasClassValues) {
                try {
                    Exp = "\t" + getClassLabel(this.Experimental[i]);
                } catch (Throwable ex) { }
            }
            s += Exp;

            String Pred = "\t" + this.Prediction[i];
            if (hasClassValues) {
                try {
                    Pred = "\t" + getClassLabel(this.Prediction[i]);
                } catch (Throwable ex) { }
            }
            s += Pred;

            if (IncludeAllInfo) {
                s += "\t" + this.Alerts[i];
            }
            Out.println(s);
            Out.flush();
        }
    }

    public void PrintToStdOut(boolean includeAllInfo){
        Print(new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8)), includeAllInfo);
    }




    public void SerializeToFile(String DestFilePath) throws IOException {
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(DestFilePath))) {
            out.writeObject(this);
        }
    }

    public static TrainingSet ReadFromSerializedFile(URL SourceFileURL) throws GenericFailureException {
        try {
            ObjectInputStream in = new ObjectInputStream(SourceFileURL.openStream());
            TrainingSet TS = (TrainingSet) in.readObject();
            in.close();
            return TS;
        } catch (IOException | ClassNotFoundException e) {
            throw new GenericFailureException(String.format(StringSelectorCore.getString("trainingset_unable_to_load"), e.getMessage()));
        }
    }
}
