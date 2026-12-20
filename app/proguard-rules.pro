# Reflection targets: hidden framework members used by the installer.
-keep class android.content.pm.IPackageInstaller { *; }
-keep class android.content.pm.IPackageInstallerSession { *; }
-keep class android.content.pm.IPackageManager { *; }
-keep class dev.ehekufa.dropload.install.InstallResultReceiver { *; }
