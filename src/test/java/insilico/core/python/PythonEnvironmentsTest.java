package insilico.core.python;

import insilico.core.python.PythonEnvironments.Interpreter;
import insilico.core.python.PythonEnvironments.Kind;
import insilico.core.tools.utils.VegaFolders;
import org.apache.commons.lang3.SystemUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks how {@link PythonEnvironments} finds an environment and builds the command that runs a script in it. Every
 * test points {@value VegaFolders#ROOT_PROPERTY} at a temporary folder holding fake interpreters: nothing is executed
 * and the real VEGA folder of the machine is never touched. {@code prepare} is not tested here, since it may download
 * conda; the regression of the Python models exercises it.
 */
class PythonEnvironmentsTest {

    private static final String ENV = "VEGA_global_V4";

    @TempDir
    Path temp;

    private String previousProperty;

    @BeforeEach
    void pointRootToTemporaryFolder() {
        previousProperty = System.getProperty(VegaFolders.ROOT_PROPERTY);
        System.setProperty(VegaFolders.ROOT_PROPERTY, temp.resolve("vega-root").toString());
        PythonEnvironments.reset();
    }

    @AfterEach
    void restoreProperty() {
        if (previousProperty == null) {
            System.clearProperty(VegaFolders.ROOT_PROPERTY);
        } else {
            System.setProperty(VegaFolders.ROOT_PROPERTY, previousProperty);
        }
        PythonEnvironments.reset();
    }

    /** Creates an empty file where the interpreter of an environment folder would be. */
    private static void fakeInterpreter(Path envFolder) throws Exception {
        Path executable = PythonEnvironments.executableIn(envFolder);
        Files.createDirectories(executable.getParent());
        Files.createFile(executable);
    }

    @Test
    void nothingIsFoundInAnEmptyRoot() {
        assertThat(PythonEnvironments.locate(ENV)).isEmpty();
        assertThat(PythonEnvironments.isPackedOnClasspath(ENV)).isFalse();
        assertThat(PythonEnvironments.isAvailableWithoutConda(ENV)).isFalse();
    }

    @Test
    void anEnvironmentFolderWithoutInterpreterIsNotFound() throws Exception {
        Files.createDirectories(VegaFolders.pythonEnv(ENV));
        Files.createDirectories(VegaFolders.condaEnv(ENV));
        assertThat(PythonEnvironments.locate(ENV)).isEmpty();
    }

    @Test
    void theExtractedEnvironmentIsFound() throws Exception {
        fakeInterpreter(VegaFolders.pythonEnv(ENV));

        Optional<Interpreter> found = PythonEnvironments.locate(ENV);

        assertThat(found).isPresent();
        assertThat(found.get().kind()).isEqualTo(Kind.EXTRACTED);
        assertThat(found.get().folder()).isEqualTo(VegaFolders.pythonEnv(ENV));
        assertThat(PythonEnvironments.isAvailableWithoutConda(ENV)).isTrue();
    }

    @Test
    void theCondaEnvironmentIsFound() throws Exception {
        fakeInterpreter(VegaFolders.condaEnv(ENV));

        Optional<Interpreter> found = PythonEnvironments.locate(ENV);

        assertThat(found).isPresent();
        assertThat(found.get().kind()).isEqualTo(Kind.CONDA);
        assertThat(found.get().folder()).isEqualTo(VegaFolders.condaEnv(ENV));
    }

    @Test
    void theExtractedEnvironmentIsPreferredToTheCondaOne() throws Exception {
        fakeInterpreter(VegaFolders.condaEnv(ENV));
        fakeInterpreter(VegaFolders.pythonEnv(ENV));

        assertThat(PythonEnvironments.locate(ENV)).get().extracting(Interpreter::kind).isEqualTo(Kind.EXTRACTED);
    }

    @Test
    void theInterpreterIsInTheRightPlaceForTheSystem() {
        Path folder = temp.resolve("env");
        Path expected = SystemUtils.IS_OS_WINDOWS ? folder.resolve("python.exe") : folder.resolve("bin").resolve("python");
        assertThat(new Interpreter(ENV, Kind.CONDA, folder).executable()).isEqualTo(expected);
    }

    @Test
    void theCommandPassesEveryArgumentSeparately() {
        Path folder = temp.resolve("with space").resolve("env");
        Interpreter interpreter = new Interpreter(ENV, Kind.EXTRACTED, folder);
        Path script = temp.resolve("a folder").resolve("app.py");

        List<String> command = interpreter.command(script, "--input", "in file.csv", "--output", "out.csv");

        assertThat(command).containsExactly(interpreter.executable().toString(), script.toString(),
                "--input", "in file.csv", "--output", "out.csv");
        assertThat(interpreter.command(null, "--version"))
                .containsExactly(interpreter.executable().toString(), "--version");
    }

    @Test
    void anExtractedEnvironmentRunsWithTheInheritedVariables() {
        Interpreter interpreter = new Interpreter(ENV, Kind.EXTRACTED, temp.resolve("env"));
        assertThat(interpreter.environment("C:\\Windows")).isEmpty();
    }

    @Test
    void aCondaEnvironmentGetsTheVariablesOfTheActivation() {
        Path folder = temp.resolve("conda").resolve("envs").resolve(ENV);
        Interpreter interpreter = new Interpreter(ENV, Kind.CONDA, folder);

        Map<String, String> variables = interpreter.environment("inherited");

        assertThat(variables).containsEntry("CONDA_PREFIX", folder.toString())
                .containsEntry("CONDA_DEFAULT_ENV", ENV);
        List<String> path = List.of(variables.get("PATH").split(File.pathSeparator.equals(";") ? ";" : ":"));
        assertThat(path.get(path.size() - 1)).isEqualTo("inherited");
        if (SystemUtils.IS_OS_WINDOWS) {
            assertThat(path).startsWith(folder.toString(),
                    folder.resolve("Library").resolve("mingw-w64").resolve("bin").toString(),
                    folder.resolve("Library").resolve("usr").resolve("bin").toString(),
                    folder.resolve("Library").resolve("bin").toString(),
                    folder.resolve("Scripts").toString(),
                    folder.resolve("bin").toString());
        } else {
            assertThat(path).startsWith(folder.resolve("bin").toString());
        }
    }

    @Test
    void aCondaEnvironmentWithoutInheritedPathHasOnlyItsFolders() {
        Interpreter interpreter = new Interpreter(ENV, Kind.CONDA, temp.resolve("env"));
        assertThat(interpreter.environment(null).get("PATH")).doesNotEndWith(File.pathSeparator);
    }

    @Test
    void aScriptIsNotRunWhenTheEnvironmentIsMissing() throws Exception {
        assertThat(PythonEnvironments.run(ENV, temp.resolve("app.py"), "--input", "x")).isFalse();
    }

    @Test
    void theMiniforgeInstallerMatchesTheProcessor() {
        assertThat(Communication.miniforgeInstaller(false, "aarch64")).isEqualTo("Miniforge3-26.3.2-2-MacOSX-arm64.sh");
        assertThat(Communication.miniforgeInstaller(false, "x86_64")).isEqualTo("Miniforge3-26.3.2-2-MacOSX-x86_64.sh");
        assertThat(Communication.miniforgeInstaller(true, "amd64")).isEqualTo("Miniforge3-26.3.2-2-Linux-x86_64.sh");
        assertThat(Communication.miniforgeInstaller(true, "aarch64")).isEqualTo("Miniforge3-26.3.2-2-Linux-aarch64.sh");
    }
}
