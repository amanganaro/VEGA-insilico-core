package insilico.core.python;

import insilico.core.exception.PythonEnvironemntFailedException;
import insilico.core.model.runner.iInsilicoModelRunnerMessenger;
import insilico.core.tools.utils.GeneralUtilities;
import insilico.core.tools.utils.VegaFolders;
import insilico.core.tools.utils.VegaLock;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.SystemUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The single place that decides which Python interpreter runs a script of a Python model or of the CDDD descriptors.
 * <p>
 * An environment ({@code VEGA_global_V4}) can be available in two forms, both under the VEGA root folder:
 * <ul>
 *     <li><b>extracted</b>: unpacked from a conda-pack archive found on the classpath
 *     ({@code /condapack-env/<env>.zip}, shipped by the win-x64 build), in {@link VegaFolders#pythonEnv(String)};</li>
 *     <li><b>conda</b>: created from the environment file by the conda installation of VEGA, in
 *     {@link VegaFolders#condaEnv(String)}.</li>
 * </ul>
 * {@link #prepare} makes an environment available, at start-up or when a model is built; {@link #run} executes a
 * script with whatever form is there, without installing anything. An extracted environment is preferred to a conda
 * one: it is the one the win-x64 build ships and the regression references were computed with.
 * <p>
 * The script is always run by the interpreter of the environment directly, never through {@code conda activate}:
 * for a conda environment the variables that the activation would set ({@code PATH}, {@code CONDA_PREFIX}) are set
 * on the process instead. This works with paths that contain spaces, does not depend on the user's shell profile and
 * saves the start-up of conda at every execution.
 */
@Slf4j
public final class PythonEnvironments {

    /** Classpath folder of the conda-pack archives. */
    private static final String PACKED_RESOURCE_FOLDER = "/condapack-env/";

    /** Environments already prepared and verified by this JVM, so that the check runs once per environment. */
    private static final Set<String> PREPARED = Collections.synchronizedSet(new HashSet<>());

    /** The two forms an environment can take. */
    public enum Kind {
        /** Unpacked from a conda-pack archive. */
        EXTRACTED,
        /** Created by conda from an environment file. */
        CONDA
    }

    /**
     * An environment found on disk, with what is needed to run a script in it.
     *
     * @param name name of the environment
     * @param kind its form
     * @param folder its folder
     */
    public record Interpreter(String name, Kind kind, Path folder) {

        /** @return the Python executable of the environment */
        public Path executable() {
            return executableIn(folder);
        }

        /**
         * @param script the script to run
         * @param params its arguments, each passed as a separate argument (no quoting needed)
         * @return the command line
         */
        public List<String> command(Path script, String... params) {
            List<String> command = new ArrayList<>();
            command.add(executable().toString());
            if (script != null) {
                command.add(script.toString());
            }
            Collections.addAll(command, params);
            return command;
        }

        /**
         * The variables to set on the process. An extracted environment runs as it always has, with the inherited
         * environment; a conda environment gets the variables {@code conda activate} would set, with its folders
         * in front of the inherited {@code PATH}.
         *
         * @param inheritedPath the {@code PATH} of the current process, may be null
         * @return the variables to set, empty for an extracted environment
         */
        public Map<String, String> environment(String inheritedPath) {
            Map<String, String> variables = new LinkedHashMap<>();
            if (kind != Kind.CONDA) {
                return variables;
            }
            List<String> path = new ArrayList<>();
            if (SystemUtils.IS_OS_WINDOWS) {
                path.add(folder.toString());
                path.add(folder.resolve("Library").resolve("mingw-w64").resolve("bin").toString());
                path.add(folder.resolve("Library").resolve("usr").resolve("bin").toString());
                path.add(folder.resolve("Library").resolve("bin").toString());
                path.add(folder.resolve("Scripts").toString());
                path.add(folder.resolve("bin").toString());
            } else {
                path.add(folder.resolve("bin").toString());
            }
            if (inheritedPath != null && !inheritedPath.isBlank()) {
                path.add(inheritedPath);
            }
            variables.put("PATH", String.join(File.pathSeparator, path));
            variables.put("CONDA_PREFIX", folder.toString());
            variables.put("CONDA_DEFAULT_ENV", name);
            return variables;
        }
    }

    private PythonEnvironments() {
    }

    /**
     * @param envFolder the folder of an environment
     * @return its Python executable: {@code python.exe} on Windows, {@code bin/python} elsewhere
     */
    static Path executableIn(Path envFolder) {
        return SystemUtils.IS_OS_WINDOWS ? envFolder.resolve("python.exe") : envFolder.resolve("bin").resolve("python");
    }

    /**
     * Looks for the environment on disk, without running anything: an extracted environment first, then a conda one.
     *
     * @param env name of the environment
     * @return the environment found, or empty if neither form has its interpreter
     */
    public static Optional<Interpreter> locate(String env) {
        Path extracted = VegaFolders.pythonEnv(env);
        if (Files.isRegularFile(executableIn(extracted))) {
            return Optional.of(new Interpreter(env, Kind.EXTRACTED, extracted));
        }
        Path conda = VegaFolders.condaEnv(env);
        if (Files.isRegularFile(executableIn(conda))) {
            return Optional.of(new Interpreter(env, Kind.CONDA, conda));
        }
        return Optional.empty();
    }

    /**
     * @param env name of the environment
     * @return true if the conda-pack archive of the environment is on the classpath and can be used on this system.
     * The archives VEGA ships are built for Windows x86_64, so elsewhere this is always false.
     */
    public static boolean isPackedOnClasspath(String env) {
        return SystemUtils.IS_OS_WINDOWS && PythonEnvironments.class.getResource(PACKED_RESOURCE_FOLDER + env + ".zip") != null;
    }

    /**
     * @param env name of the environment
     * @return true if the environment can be made available without conda: it is already on disk, or its archive is
     * on the classpath. When false, {@link #prepare} needs conda, which it downloads if missing.
     */
    public static boolean isAvailableWithoutConda(String env) {
        return locate(env).isPresent() || isPackedOnClasspath(env);
    }

    /**
     * Makes the environment available, in this order:
     * <ol>
     *     <li>an extracted environment that answers is used as it is;</li>
     *     <li>a conda environment that answers is used as it is;</li>
     *     <li>if the conda-pack archive is on the classpath, it is extracted;</li>
     *     <li>otherwise conda is installed, if missing, and the environment is created from {@code environmentFile}.</li>
     * </ol>
     * An extracted environment that does not answer is extracted again. The result is remembered for the rest of the
     * JVM, so the models sharing an environment check it only once.
     *
     * @param env name of the environment
     * @param environmentFile the environment file to create it from with conda; may be null when the environment is
     *                        expected to be on disk or on the classpath
     * @param messenger receives the progress messages, may be null
     * @return true if the environment is ready to run scripts
     * @throws PythonEnvironemntFailedException if extracting, installing conda or creating the environment fails
     *                                          with an error rather than a negative answer
     */
    public static synchronized boolean prepare(String env, Path environmentFile, iInsilicoModelRunnerMessenger messenger) {
        if (PREPARED.contains(env) && locate(env).isPresent()) {
            return true;
        }
        // held from the check to the end of the installation, so that another process sharing the VEGA root neither
        // extracts nor creates the same environment at the same time
        VegaLock.Hold hold;
        try {
            hold = VegaLock.acquire(messenger == null ? null : messenger::SendMessage);
        } catch (IOException ex) {
            log.error("Unable to lock the VEGA folder to prepare the Python environment {}: {}", env, ex.getMessage());
            throw new PythonEnvironemntFailedException(ex.getMessage());
        }
        try (hold) {
            return prepareHoldingLock(env, environmentFile, messenger);
        }
    }

    private static boolean prepareHoldingLock(String env, Path environmentFile, iInsilicoModelRunnerMessenger messenger) {
        try {
            Communication communication = new Communication();

            Optional<Interpreter> found = locate(env);
            if (found.isPresent() && answers(found.get())) {
                log.info("Python environment {} ready ({}, {}).", env, found.get().kind(), found.get().folder());
                PREPARED.add(env);
                return true;
            }

            boolean ready;
            if (isPackedOnClasspath(env)) {
                send(messenger, "Extracting the Python environment " + env);
                // a broken or partial extraction would be found again by locate()
                VegaFolders.remove(VegaFolders.pythonEnv(env));
                ready = communication.configurePythonEnv(env);
            } else {
                if (!communication.checkConda()) {
                    send(messenger, "Installing conda");
                    if (!communication.installConda()) {
                        log.error("Conda could not be installed: the Python environment {} is not available.", env);
                        return false;
                    }
                }
                if (environmentFile == null || !Files.isRegularFile(environmentFile)) {
                    log.error("No environment file to create the Python environment {} from: {}", env, environmentFile);
                    return false;
                }
                send(messenger, "Creating the Python environment " + env + " with conda");
                ready = communication.configureCondaEnv(env, environmentFile);
            }

            found = locate(env);
            ready = ready && found.isPresent() && answers(found.get());
            if (ready) {
                log.info("Python environment {} ready ({}, {}).", env, found.get().kind(), found.get().folder());
                PREPARED.add(env);
            } else {
                log.error("Python environment {} is not available.", env);
            }
            return ready;

        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.error("Python environment {} not prepared: {}", env, ex.getMessage());
            throw new PythonEnvironemntFailedException(ex.getMessage());
        }
    }

    /**
     * Runs a script in the environment, with the interpreter {@link #locate} finds. Nothing is installed here: the
     * environment must have been prepared.
     *
     * @param env name of the environment
     * @param script the script to run
     * @param params its arguments, each passed as a separate argument
     * @return true if the script ended with exit code 0, false if it failed or the environment is not available
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the wait for the process is interrupted
     */
    public static boolean run(String env, Path script, String... params) throws IOException, InterruptedException {
        Optional<Interpreter> found = locate(env);
        if (found.isEmpty()) {
            log.error("Python environment {} not found in {} nor in {}: it has not been prepared.", env,
                    VegaFolders.pythonEnv(env), VegaFolders.condaEnv(env));
            return false;
        }
        Interpreter interpreter = found.get();
        log.info("Executing script {} in Python environment {} ({}).", script, env, interpreter.kind());
        return GeneralUtilities.executeCommandLine(interpreter.environment(System.getenv("PATH")),
                interpreter.command(script, params));
    }

    /** Forgets which environments were prepared, so that the next {@link #prepare} checks them again. */
    public static void reset() {
        PREPARED.clear();
    }

    /** @return true if the interpreter of the environment starts and reports its version */
    private static boolean answers(Interpreter interpreter) throws IOException, InterruptedException {
        return GeneralUtilities.executeCommandLine(interpreter.environment(System.getenv("PATH")),
                interpreter.command(null, "--version"));
    }

    private static void send(iInsilicoModelRunnerMessenger messenger, String message) {
        log.info(message);
        if (messenger != null) {
            messenger.SendMessage(message);
        }
    }
}
