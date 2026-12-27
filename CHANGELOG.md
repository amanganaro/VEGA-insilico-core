# Changelog

History of the InSilico Core library. Until version 1.3.21 it was kept in `src/main/resources/version/version.xml`,
which also carried the version number; the version is now taken from the pom at build time, so only the history
remains and it lives here.

## 1.4.2 - 2026-12-07

**This release changes predictions.** CDK goes from 2.3 to 2.14.1, which perceives the aromaticity of some rings
differently and fixes the XLogP of N-acylated amino acids. Measured on the whole model suite, 108 modules give
identical results and 13 differ, each on a single molecule of its training set (three for two of them). Full
account, per molecule and per model, in the trial report.

- **CDK 2.14.1** in place of 2.3. Known effects:
  - **rings holding phosphorus (P-N and P-O) are now aromatic.** `ElectronDonation.cdk()` used to exclude a ring
    phosphorus by element (contribution -1); it now lets it donate (contribution 1), so a cyclophosphazene reaches
    six pi electrons and satisfies Huckel. The input form is irrelevant: the core re-perceives aromaticity from
    scratch. Constitutional descriptors move accordingly (for Apholate nDB 3 -> 0, nAB 0 -> 6, nBm 3 -> 6, SCBO
    unchanged), and so does the regenerated SMILES.
  - **rings holding N-O-N or N-N** are perceived as aromatic in a few cases, with the same mechanism: `N.sp3` and
    `O.sp3` are new entries of the electron donation table, both donating two.
  - **XLogP of N-acylated amino acids**: CDK corrected the SMARTS of the C-terminal amino acid correction, which no
    longer matches a residue whose nitrogen is acylated. Cephalexin goes from -2.192 to -0.026.
  - The models that predict from the SMILES string rather than from the structure, the CORAL ones, are the most
    exposed: they receive the regenerated SMILES, so a ring turning aromatic changes their input.
  - Similarity is unaffected by the library change: the fingerprints VEGA uses are the CDK 2.3 implementations
    frozen in `insilico.core.similarity.legacy`. What moves is only what follows from a changed perception.
- `log4j-api` is pinned to 2.26.1 in `dependencyManagement`: poi-ooxml brings 2.24.3 while CDK brings log4j-core
  2.26.1, and the two must match.
- `commons-lang3` 3.21.0 and `commons-io` 2.22.0 are declared directly, at the highest version requested in the
  tree (opencsv and poi ask for older ones than euclid and cmlxom of CDK): the core uses both, and a consumer with
  `requireUpperBoundDeps`, such as the GUI, no longer fails on them.
- **`project.build.sourceEncoding` is UTF-8.** Without it javac read the sources with the console encoding, and
  on a Windows shell using code page 850 the two descriptor names holding an en dash, `nCb-` and `nR#C-` of
  `FunctionalGroups`, came out mangled: a model looking them up by name received `MISSING_VALUE`, so every
  molecule failed with "Unable to calculate some molecular descriptors". TPO Oberon (TPO_OBERON) was the only
  model feeding one of the two into its descriptors, and the only one that broke. The build result no longer
  depends on the console that runs it.
- **Fullerene C60 is now a valid molecule.** CUR-366 of the golden dataset used to be rejected by the
  normalization; it is parsed and normalized without trouble by CDK 2.14.1, so its category goes from
  `invalid:normalization` to `rings:fused` and it takes part in the descriptor and similarity references.
- **Path based descriptors refuse structures that are too cyclic.** Now that fullerenes are accepted as
  molecules, the descriptors that enumerate every simple path of the graph are reachable, and on such structures
  they never finish: the cost grows exponentially with the cyclomatic number `C = m - n + c`, while it only grows
  quadratically with the number of atoms. A guard rejects the molecule when `C` reaches 18
  (`MoleculeUtilities.MAX_CYCLOMATIC_NUMBER_FOR_PATHS`), raising a `GenericFailureException` that the descriptors
  turn into `MISSING_VALUE`, so the model refuses to predict instead of returning a plausible and wrong number.
  It guards the three families that enumerate paths: `DistanceDetourMatrix` through
  `InsilicoMolecule.GetMatrixDistanceDetour`, which covers the eight modules using it, plus `MoleculePaths` and
  `EmbeddedDescriptors.GetAtomsPaths`, each duplicated across the model modules.
  - The threshold comes from measurement. The fullerene series is the worst case at a given `C`: C30 (`C` = 16)
    takes 155 seconds on the slowest model, C36 (`C` = 19) was still running after 15 minutes. The highest value
    over the 217667 molecules of every training set is 17, so **no molecule we calculate today is rejected**;
    compared model by model on benzene, C20 and C30, no result changes.
  - With the guard the whole C60, which used to hang, runs over all 144 models in 4.6 minutes, 8.5 seconds at
    worst, no timeout and no exhausted memory.
- The golden tests honour `-Dregression.skip` as the model regression tests already did: a molecule listed there is
  neither converted nor compared, and it is dropped from the reference files too. It is the way to leave out a
  molecule that makes a descriptor hang, without touching the dataset.
- Golden reference files regenerated: the descriptor blocks change on four molecules (the three with phosphorus and
  the fullerene) and the similarity matrix on 1646 pairs out of 172578 (1.0%), all of them pairs involving one of
  the three molecules with phosphorus, mean absolute change 0.011.
- **Molecule pictures in the PDF reports are no longer black squares.** CDK 2.14.1 returns depictions on a
  transparent background, and `Depiction` copied them onto an RGB image without painting it first, so every
  transparent pixel turned black. The background is now painted white before the copy, and the rendering hints
  are set before drawing instead of after.
- **The report banners point to www.vegahub.eu.** The four cover and references banners in `images/` carry the new
  address in place of www.vega-qsar.eu; the previous ones are kept as `*_old.png`. So does the closing paragraph of
  the multiple models report (`report_generator_paragraph_disclaimer`), which now calls the application VEGA
  instead of VegaNIC. The unused copy of the report
  images under `src/main/java/insilico/core/model/report/pdf/images` is removed: Maven never packaged it, and the
  reports load everything from the resources.

## 1.4.1 - 2026-12-06

Nothing here changes a prediction.

- **Lock on the VEGA root.** `VegaLock` locks `<root>/.vega-lock`, so two processes sharing the root (the GUI and the
  regression tests of a model module, two GUIs) no longer install at the same time. Before, both could find a folder
  missing and extract it together, or one could run a model from a folder the other was still writing. The lock is
  held from the check to the end of the installation by the model files extraction
  (`InsilicoModelPython.setSupportFiles`), the CDDD files extraction and cleanup (`CdddDescriptors.setSupportFiles`)
  and `PythonEnvironments.prepare`. A second process waits and logs that it is waiting. The lock is reentrant within
  a JVM, and the operating system releases it if the process dies.
- **Record of the installed version.** `VegaInstallation.update(name, version, variant)` writes
  `<root>/vega.properties`: application name, version and build variant, Core version, and the dates the folder was
  first prepared and last updated. The application calls it at start-up. When the version or the variant changes,
  or the file is missing, `models/` and `descriptors/` are discarded and the models extract them again. Until now
  they were extracted only when missing, so a release shipping a different archive under the same name kept the old
  files. The Python environments and conda are never touched. A folder holding a file in use (Windows) is left
  whole and the version is not recorded, so the next start tries again.
- `VegaFolders.VegaFile` names the files kept directly in the root: `vega.cfg` (user settings, owned by the
  application), `vega.properties` and `.vega-lock`.
- **Uninstallation removes everything of VEGA.** `VegaFolders.removeAll()` replaces `removeAll(boolean includeLogs)`.
  It holds the lock and deletes every VEGA folder and file, logs and settings included, then the lock file and the
  root if nothing else is left. Files that are not part of VEGA are still never deleted, which matters when the root
  has been moved to a folder holding something else. Deletion goes on after a failure and reports the first one.
  The logs used to survive the uninstallation: deleting a folder loaded `FileUtilities`, whose logger started log4j
  again after the application had shut it down, and the reopened log file could not be deleted. `VegaFolders` now
  deletes through commons-io directly, and `VegaLock` takes its logger only when it has something to log.
- **Messages while installing.** `VegaLock.acquire(onWait)` and `VegaInstallation.update(..., onWait)` tell the
  application when they have to wait for another VEGA, which can last minutes while it extracts a Python environment;
  the model files extraction, the CDDD descriptors and `PythonEnvironments.prepare` pass their messenger. A Python
  model now reports when it extracts its files ("Extracting the files of model ..."), which happens for every
  Python model after a version change and used to leave the previous message on screen.

## 1.4.0 - 2026-12-05

First published on 2026-12-04, published again with the same version on 2026-12-05 with the Python environment
resolver below, again with the environment rename below, and again with the molecular weight fix below, before
anyone used it.

- The Python environment is now **`VEGA_global_V4`**, and it no longer carries TensorFlow. The
  `tensorflow==2.10.0` line of the environment file was dead weight: no model script imports TensorFlow or Keras,
  and nothing in the Core ever looked for it. It cost 1.3 GB of the 2.3 GB packed environment. The environment is
  renamed rather than rebuilt under the same name because an environment already on disk is never updated — the only
  check is that its interpreter reports a version — so a new name is what makes an installation pick up the smaller
  one. **This requires `InSilico:VegaPythonEnv-Global` 1.1.0**, which carries `condapack-env/VEGA_global_V4.zip`,
  and the republished model artifacts, whose archives carry the renamed environment file. Predictions do not change:
  the environment resolves to the same package versions as before, down to the same BLAS.
  **An installation that has already run models keeps its extracted model folders**, which hold the old environment
  file: a model folder is extracted only when it is missing. On the conda path (the `generic` build, Linux, macOS)
  the Core will not find `VEGA_global_V4.yml` there and the model will fail to start. Delete `~/vega-gui` once, by
  hand.
- CDDD descriptors 1.1.0: the encoder runs in NumPy instead of TensorFlow. **This requires
  `InSilico:VegaResources-Cddd` 1.2.0**, which carries `descriptor/cddd_1_1_0.zip`; with an older artifact the Core
  stops with an error that names the dependency to update.
- The CDDD folder is versioned like the Python model folders: `CdddDescriptors.CDDD_REFERENCE_NAME` (`cddd_1_1_0`)
  names both the resource zip and the folder `descriptors/cddd_1_1_0` it is extracted to, so a new CDDD release is
  always extracted again instead of reusing the files of an older one. Once the current version is in place, the
  folders of other releases (`cddd_*`, and the unversioned `descriptors/cddd` with its 635 MB TensorFlow checkpoint)
  are deleted. The check on the `LOCAL_MODEL_DIR` marker of `app-cddd.py` is gone.
- CDDD runs in `VEGA_global_V3`, the environment of the Python models; `VEGA_cddd_V2` (Python 3.6, TensorFlow 1.10)
  is no longer used, and the optional dependency on `InSilico:VegaPythonEnv-Cddd` is removed.
- Reproducibility: the filler molecules up to a multiple of 128 rows added by `app-cddd.py` (VegaResources-Cddd
  1.1.0 and 1.1.1) are replaced by an encoder that always multiplies blocks of 16 rows, padded with empty rows, so the
  descriptors of a molecule do not depend on what is computed with it. The guarantee holds within one installation;
  see the README.
- `VegaFolders.cddd()` becomes `VegaFolders.cddd(String)`, taking the versioned name.
- **Predictions can change** slightly: the descriptors differ from the TensorFlow ones by at most 3.2e-06. On the
  training sets and the golden dataset of the 29 models that use them, four molecules change class, all within 0.02
  of the 0.5 boundary: three of ACE_ONTOX and one of BMP_ONTOX. Details in the CHANGELOG of VEGA-python-models.
- New `insilico.core.python.PythonEnvironments`, the single place that decides which Python runs a script.
  `prepare` uses an extracted environment, then a conda one, then extracts the conda-pack archive on the classpath,
  and as a last resort installs conda and creates the environment from the model's yml file; `run` starts the
  interpreter directly on every system, setting the variables of `conda activate` for a conda environment. Python
  models and CDDD descriptors now also run in a conda environment: the generic build no longer fails at the first
  prediction on Windows, and CDDD works on Linux and macOS.
- `InsilicoModelPython` and `CdddDescriptors` gain `prepareEnvironment()`; `configureCondaEnv` and
  `configurePythonEnv` call it. Conda is no longer installed by the constructors.
- `Communication`: the script execution methods are removed, and so is the download of Linux environments from a
  server that no longer serves them. macOS on Apple Silicon gets the arm64 Miniforge.
- The resolver does not change predictions: the regression of the 29 Python models is identical.
- Test-jar: the reference files written by the model regression name the model version in their metadata line
  (`model=<version>`), read from the model XML.
- **Molecular weight fix.** `InsilicoMolecule.GetMolecularWeight()` lost every hydrogen of the molecule when its
  SMILES contained the letter `H`: `SetSMILESAndStructure` took that as a sign of explicit hydrogen atoms, also for
  the `H` of `[Hg]`, while the normalization had already made them implicit, so the implicit counts were skipped.
  Molecules whose canonical SMILES has `[nH]`, `[NH+]`, `[Hg]` and the like got the mass of the heavy atoms only
  (serotonin 164.12 instead of about 176.2). The explicit hydrogen flag is no longer guessed from the SMILES: the
  structure given to `SetSMILESAndStructure` is H-depleted and the flag starts false. The molecule cache keeps the
  H-depleted and the H-filled structure apart, the H-filled one derived from the other; `SetExplicitHydrogen` only
  chooses which one is used, and clears the data computed from the structure (rings, matrices, basic descriptors)
  only when the flag actually changes. The molecular weight is always computed on the H-depleted structure and no
  longer depends on the flag. `InsilicoMoleculeCache.SetStructure(String)`, unused, is removed.
- **Results can change** where a model uses the Core molecular weight: among the models, only DaphniaDemetra, whose
  mg/L prediction and Molecular Weight column change for the molecules above (the -log(mol/l) prediction does not).
  `TrainingSet.Build` stores the same value in the training set molecular weights.

## 1.3.25 - 2026-11-22

- New class `insilico.core.tools.utils.VegaFolders`: every local file VEGA installs now lives under a single root,
  `~/vega-gui` by default (overridable with `-Dvega.home` or `VEGA_HOME`), with the subfolders `logs`, `conda`,
  `python`, `models`, `descriptors`, `padel` and `temp` (see the README). `Communication`, `InsilicoModelPython` and
  `CdddDescriptors` take their paths from it instead of building them by hand.
- The layout starts from an empty folder whose name differs from the one of the previous releases (`~/vega`,
  `vega-models`, `cddd`, `vega-padel`): conda, the Python environments, the model scripts and the CDDD files are
  installed again the first time. The old folders are neither migrated nor deleted.
- The trained CDDD encoder (`default_model`) is no longer copied to the location of the cddd library
  (`AppData/Local/cddd` on Windows): it stays next to `app-cddd.py` in `descriptors/cddd`. **This requires
  `InSilico:VegaResources-Cddd` 1.1.1 or later**, whose script reads it from there; with an older zip the Core
  stops with an error that names the dependency to update. The model modules using CDDD must move to 1.1.1 together
  with this Core.
- `FileUtilities.extractFilesFromZip` reads the archive through `ZipFile` (central directory) instead of
  `ZipInputStream` (local headers). The model zip of MitochondrialDysfunction 1.0.2 and 1.1.0 has wrong sizes in its
  local headers: `ZipInputStream` stopped with "invalid entry size", so every fresh installation lost all the Python
  models; such archives are now extracted correctly.
- Model regression (test-jar): every module run with `-Pregression` also gets a "resource zips" test, which reads
  each zip in `target/classes` with `ZipInputStream` and fails if one cannot be read, so a broken zip is caught
  before a release instead of on a fresh installation.
- Fixes found on the way: on a failed conda download Windows ran `del` on the conda folder, which does not delete
  folders; `removePythonEnv` always logged "Error"; on macOS `executePureCommandInPythonEnv` ran an empty path.
- No prediction changes: CDDD descriptors are byte-identical with the encoder read from the new folder.

## 1.3.24

- The serialized CDDD model `descriptor/cddd.zip` (587 MB) is no longer inside the Core jar: it moved to the
  artifact `InSilico:VegaResources-Cddd`, which the model modules using CDDD descriptors declare (the Core keeps it
  only as a test dependency). The Core jar goes from 590 MB to 2.9 MB. The Core code is unchanged apart from a
  clearer error when the zip is missing from the classpath.
- Note for whoever upgrades: the zip that the Core carried up to 1.3.23 held an old `app-cddd.py`, without the
  filling to 128 rows that makes CDDD reproducible; VegaResources-Cddd 1.1.0 carries the corrected script.
- Dependency cleanup, republished as the same 1.3.24 since no output changes:
  - Guava 33.6.0-jre → 33.8.0-jre. The core does not use it, but the direct declaration is what moves CDK 2.3 off
    the guava 17.0 its 23 modules declare, so it stays, now with a comment saying why.
  - jackson-databind and jackson-core 2.22.0 → 2.22.3.
  - Jena, JUnit 4 + Hamcrest and Xalan excluded from `cdk-bundle`: CDK brings them but the core never uses them.
- New package `insilico.core.similarity.legacy`, published in the same 1.3.24 since the results do not change. It
  holds the CDK 2.3 implementation of `Fingerprinter`, `ExtendedFingerprinter` and `PubchemFingerprinter`
  (`LegacyFingerprinter`, `LegacyExtendedFingerprinter`, `LegacyPubchemFingerprinter`: verbatim CDK sources, LGPL,
  original authors and license kept). `SimilarityDescriptorsBuilder` and `ScreeningFingerprint` now use them.
  - Why: the fingerprints of the training-set molecules are serialized in the `ts_*.dat` files. A molecule counts as
    being in the training set when the similarity score is exactly 1, so a single changed bit loses that match and
    silently changes the applicability domain, the experimental values and the kNN predictions. CDK changed all
    three fingerprinters after 2.3, so the fingerprints are now kept in the core and no longer follow the CDK
    version.
  - On CDK 2.3 this is the very same code: golden tests and the model regression on the core dataset are unchanged
    (measured).

## 1.3.23

- PaDEL descriptors run out of process: PadelAdapter 0.4 talks to PadelService, so PadelFullLib (with its old CDK
  and the unrelocated Guava, Jena, ICU4J and RapidMiner it bundles) is no longer on the classpath of the core and the
  models. Models that call the old adapter API (`SetSMILES`/`CalculateDescriptors`) must move to
  `newRequest(...).add(...).calculate()`.
- `SludgeDescriptors` calculates its 13 descriptors in a single request per molecule; values unchanged.

## 1.3.22

- The version reported by `InsilicoInfo` is taken from the pom at build time instead of a hand-maintained XML
  resource, which had already drifted (it declared 1.3.20 while the library was 1.3.21).
- `InsilicoInfo.getMajor()`, `getMinor()` and `getRevision()` removed: `getVersion()` returns the whole version
  string as the pom declares it.
- Version history moved from `version/version.xml` to this file.

## 1.3.21

- Model regression test support: the shared base classes are published in the test-jar.
- Batch execution for Python models: one process per set instead of one per molecule, with the returned rows
  matched by SMILES rather than by position.
- Golden tests for the descriptor blocks and the similarity matrix.

## 1.3.20

- Removed support for PMML models (moved to the Core-Aux artifact).

## 1.2.7

- Added alerts for Reprotox-IRFMN.

## 1.2.6

- Modified sulfonic fragment for Meylan LogP (also modifies Meylan BCF).
- Modified -Cl aliphatic attack for Meylan LogP (also modifies Meylan BCF).
- Small fix in nRSR and nRSSR functional groups (added exception for C-S-C=S).

## 1.2.5

- Modified AD output, now AD assessment provided as a separate column in output.
- Fixed PNG for ER/CERAPP alert set.
- Added Barysz matrix.
- Implemented BIC descriptors (information content).
- Implemented IVDE.
- Implemented MAXDN, MAXDP.
- Corrected nRNNOx group in Functional Groups count.
- Added catch for error with very long SMILES (>1000 atoms) from the CDK canonical labeler.
- Added wrapper for ANN models from PMML files.
- Added fix for aromaticity detection for P with valence 5 in rings.

## 1.2.4

- Extension of Information Content descriptors with the CICk series.
- Added hepatotoxicity structural alerts.
- Added descriptors/fragments for kM.

## 1.2.3

- Correction for the Benigni-Bossa ruleset.

## 1.2.2

- Correction in similarity calculation for the Bray-Curtis index (non binary distance index) to avoid a global
  similarity of zero for strongly different compounds.
- Correction for the Benigni-Bossa SA1 image.
- Correction in the description of 2 structural alerts for sediment persistence.
