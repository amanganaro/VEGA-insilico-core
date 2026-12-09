package insilico.core.model.trainingset;

import insilico.core.exception.GenericFailureException;
import insilico.core.knn.insilicoKnn;
import insilico.core.knn.insilicoKnnPrediction;
import insilico.core.model.iInsilicoModel;
import insilico.core.molecule.InsilicoMolecule;
import insilico.core.molecule.conversion.SmilesMolecule;


public class TrainingSetBuilder {


    /**
     * Build the training set for a KNN (insilicoKnn class) model. First the TS is created, without predictions. The
     * same TS is then used by the KNN object to make predictions, and fill them in the TS itself.
     *
     * @param molFilePath
     * @param Model
     * @param knnModel
     * @return
     * @throws GenericFailureException
     */
    public static TrainingSet BuildForKNN(String molFilePath, iInsilicoModel Model, insilicoKnn knnModel)
            throws GenericFailureException {

        // build the TS without running the model for setting predictions
        TrainingSet TS = new TrainingSet();
        TS.Build(molFilePath, Model,false, false, false);

        // use the same TS to run the insilicoKnn model, and fill the TS prediction array
        for (int i=0; i<TS.MoleculesSize; i++) {
            InsilicoMolecule mol = SmilesMolecule.Convert(TS.SMILES[i]);
            insilicoKnnPrediction pred = knnModel.Calculate(mol, TS, true);
            TS.Prediction[i] = (float)pred.getPrediction();
        }

        return TS;
    }

}
