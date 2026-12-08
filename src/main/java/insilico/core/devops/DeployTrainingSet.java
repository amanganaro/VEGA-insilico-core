package insilico.core.devops;

import insilico.core.model.InsilicoModel;
import insilico.core.model.InsilicoModelPython;
import insilico.core.model.runner.iInsilicoModelRunnerMessenger;
import lombok.extern.slf4j.Slf4j;



//
// TODO - check the other class ModelsDeployment, possibly can be removed and copy useful methods in utils
//

@Slf4j
public class DeployTrainingSet {
    /**
     *  Model deployment - used to build of the training set (read original TS from txt file, add predictions calculated
     *  by the model, serialize the file). The automation is handled with maven, in the models projects.
     */


    public static void deployModelTrainingSet(String ClassName, String AdditionalTag) throws Exception {

        InsilicoModel model = null;

        // retrieve and prepare the InsilicoModel from the given class name via reflection
        try {

            Class<?> modelClass = Class.forName(ClassName);

            // special case - python (super)model that contain different models, which should be specified in the
            // constructor with their tag
            Object instance;
            if (InsilicoModelPython.class.isAssignableFrom(modelClass)) {
                if (AdditionalTag.equals("VOID")) {
                    instance = modelClass.getDeclaredConstructor(boolean.class, iInsilicoModelRunnerMessenger.class).newInstance(true, null);
                } else {
                    instance = modelClass.getDeclaredConstructor(boolean.class, iInsilicoModelRunnerMessenger.class, String.class).newInstance(true, null, AdditionalTag);
                }
            } else
                instance = modelClass.getDeclaredConstructor().newInstance();
            model = (InsilicoModel) instance;

        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("The class was not found: " + ClassName);
        } catch (Exception e) {
            throw new IllegalStateException("Error while loading the class " + ClassName + " - " + e.getMessage());
        }


        // build Training Set, relying on the method in the model object. The method for generic models is
        // available in the InsilicoModel class, all models that have specific and custom issues should
        // have an override. The method serializes the resulting TS to file (warning - existing serialized
        // files are overwritten).
        model.ProcessTrainingSet();

    }


    /**
     * main method, needed for use from the exec-maven-plugin
     *
     * @param args
     */
    public static void main(String[] args) throws Exception {

        if (args.length != 3)
            throw new IllegalArgumentException("Model deployment method called with wrong number of arguments");

        String className = args[0];
        String additionalTag = args[1];
        String packaging = args[2];

        // the parent (aggregator) project inherits the plugin too, but it has no model
        if ("pom".equals(packaging)) {
            log.info("Project with packaging 'pom': no training set to build");
            return;
        }

        deployModelTrainingSet(className, additionalTag);

    }
}
