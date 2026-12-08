# VEGA - Core libraries

Core libraries for the VEGA project - Updated to CDK 2.3, OpenJDK 17

## Local folders

VEGA keeps the files it installs on the user's machine (Python environments, model scripts, logs…) under a single
root folder. The layout is defined in one place, `insilico.core.tools.utils.VegaFolders`, which returns the paths,
creates the folders when needed and removes them on uninstallation.

```
~/vega-gui/
├── logs/                  application logs
├── conda/                 conda installation (Miniconda on Windows, Miniforge on Linux and macOS)
│   └── envs/<env>/        environments created from the yml files
├── python/<env>/          environments extracted from the conda-pack archives
├── models/<modelRef>/     scripts and data files of the Python models
├── descriptors/cddd_<v>/ scripts, environment files and trained encoder of the CDDD descriptors
├── padel/                 PaDEL descriptor service
├── temp/                  temporary files
├── vega.cfg               settings chosen by the user, read by the application
├── vega.properties        the application that last prepared the folder (VegaInstallation)
└── .vega-lock             lock held while installing (VegaLock)
```

Three files live directly in the root, named by `VegaFolders.VegaFile`:

- `vega.cfg` holds the settings of the user. Its keys belong to the application (the GUI documents them in the file
  itself); the Core only names the file.
- `vega.properties` records the application name, version and build variant, the Core version, and when the folder
  was first prepared and last updated. `VegaInstallation.update(name, version, variant)`, called by the application
  at start-up before any model is built, compares it with the running application: when the version or the variant
  differs, or the file is missing, it discards `models/` and `descriptors/`, which the models extract again from the
  jar. Those folders are extracted only when missing, so without this a release shipping a different archive under
  the same name would keep the old files. The Python environments and conda are never touched: they are large, and an
  environment that changes gets a new name. A folder is discarded by moving it to `temp/` in one step, so a folder
  with a file in use (Windows) stays whole; the version is then not recorded and the next start tries again.
- `.vega-lock` keeps two processes sharing the root (the GUI and the regression tests of a model module, two GUIs)
  from installing at the same time. `VegaLock.acquire()` locks it, waiting for any other holder, and is held from the
  check to the end of the installation by the model files extraction (`InsilicoModelPython.setSupportFiles`), the
  CDDD files extraction (`CdddDescriptors.setSupportFiles`), `PythonEnvironments.prepare` and
  `VegaInstallation.update`. It is reentrant within a JVM; the operating system releases it if the process dies, so
  no stale lock is left. The file is never deleted.

The root is `~/vega-gui` on every operating system. It contains no space on purpose, because the conda installers do
not accept paths with spaces. It can be moved with the system property `-Dvega.home=<path>` or, if that is not set,
with the environment variable `VEGA_HOME`, for instance when the user name contains a space.

The name differs on purpose from the folders used by the VEGA releases before this layout (`~/vega`, `vega-models`,
`vega-padel`): the two can live on the same machine without sharing anything, and this layout starts from an empty
folder. The old folders are not migrated nor deleted here; they are removed by the uninstallation procedure of the old
releases.

Deleting is restricted to the root: `VegaFolders` refuses to remove any path outside it. An uninstallation
(`VegaFolders.removeAll()`) holds the lock and removes everything listed above, logs and settings included, then the
lock file and the root itself if nothing else is left. It never removes other files found in the root, which matters
when the root has been moved to a folder that holds something else.

The PaDEL service is not part of the Core: the application points it at `padel/` through the system property
`vega.padel.folder` read by PadelAdapter.

## Python environments

The Python models and the CDDD descriptors run in the conda environment `VEGA_global_V4`. Which interpreter runs a
script is decided in one place, `insilico.core.python.PythonEnvironments`:

- `prepare(env, ymlFile, messenger)`, called when a model or the CDDD descriptors are built (unless the environment
  check is bypassed), makes the environment available. It uses an environment extracted in `python/<env>/` if its
  interpreter answers, then one created by conda in `conda/envs/<env>/`; otherwise it extracts the conda-pack archive
  `/condapack-env/<env>.zip` if it is on the classpath (Windows only: the win-x64 build of the GUI ships it), and as a
  last resort installs conda, if missing, and creates the environment from the yml file of the model. Each model
  ships its own copy of the yml file, identical in every model, so that a model can also be used on its own.
- `run(env, script, params)` runs a script with the interpreter of whatever form is on disk, preferring the extracted
  one, and installs nothing. The interpreter is started directly, on every system: for a conda environment the
  variables `conda activate` would set (`PATH`, `CONDA_PREFIX`) are set on the process instead.

## CDDD descriptors

The CDDD descriptors are computed by a Python script of VEGA-python-models (`descriptors/cddd_<version>`), shipped
as a versioned zip by `InSilico:VegaResources-Cddd`. `CdddDescriptors.CDDD_REFERENCE_NAME` names the version this
Core expects (`cddd_1_1_0`, carried by VegaResources-Cddd 1.2.0): the zip `/descriptor/cddd_1_1_0.zip` is
extracted to `descriptors/cddd_1_1_0/` the first time, as the Python models are extracted to `models/<modelRef>/`.
The version in the folder name is the version check: a new CDDD release is extracted into a new folder, and the
folders of other releases (`cddd_*`, and the unversioned `cddd` of the TensorFlow releases) are then deleted.

The encoder runs in NumPy, in the `VEGA_global_V4` environment shared with the Python models; the TensorFlow 1.10
environment `VEGA_cddd_V2` is no longer used. The trained weights are in `encoder_model/cddd_encoder.npz`, next to
`app-cddd.py`, which reads them from there.

A molecule always gets the same descriptors, whatever else is computed with it: the encoder multiplies matrices of
a fixed number of rows (16), padding with empty rows, so the math library always sees the same shape and sums in
the same order. Neither the Core nor the script adds filler molecules any more: up to VegaResources-Cddd 1.1.1
the script padded the input to a multiple of 128 rows. The guarantee holds within one installation, not across
machines with a different BLAS or CPU: the README of VEGA-python-models explains why, and its
`tools/check_encoder_determinism.py` has to pass on every machine VEGA is deployed to.

## Deployment of models

QSAR models (from the VEGA-models-* repositories) have an internal serialized .dat file containing the training set
(to avoid re-calculations each time a model is started). To prepare and deploy a model, the main POM in each
VEGA-models-* repository has a plugin that is triggered with the Maven profile `deploy-ts` and creates the .dat
file by reading the .txt resource (containing the training set SMILES and experimental values) and adding the 
predicted values calculated by the model.

The plugin is activated in the `prepare-package` Maven lifecycle step (so just before the `package` step) and copies
the .dat file both in the jar file that will be generated and in the resources in the source code.

The `InsilicoModel` class contains the default pipeline to do this. If a model has some specific non-default way to
build the dataset and/or calculate the prediction (e.g. KNN models), the method `BuildTrainingSet()` should be 
overridden.

---   

Released under the LGPL v.3 license.