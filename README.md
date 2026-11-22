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
├── descriptors/cddd/      script and environment file of the CDDD descriptors
├── padel/                 PaDEL descriptor service
└── temp/                  temporary files
```

The root is `~/vega-gui` on every operating system. It contains no space on purpose, because the conda installers do
not accept paths with spaces. It can be moved with the system property `-Dvega.home=<path>` or, if that is not set,
with the environment variable `VEGA_HOME`, for instance when the user name contains a space.

The name differs on purpose from the folders used by the VEGA releases before this layout (`~/vega`, `vega-models`,
`vega-padel`): the two can live on the same machine without sharing anything, and this layout starts from an empty
folder. The old folders are not migrated nor deleted here; they are removed by the uninstallation procedure of the old
releases.

Deleting is restricted to the root: `VegaFolders` refuses to remove any path outside it, and an uninstallation removes
only the subfolders listed above, never other files found in the root.

The trained CDDD encoder stays in `descriptors/cddd/default_model`, next to `app-cddd.py`, which reads it from there:
this needs `InSilico:VegaResources-Cddd` 1.1.1 or later. The PaDEL service is not part of the Core: the application
points it at `padel/` through the system property `vega.padel.folder` read by PadelAdapter.

---   

Released under the LGPL v.3 license.