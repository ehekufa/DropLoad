package android.content.pm;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;

/**
 * Only the type is needed: obtaining it from {@link IPackageInstaller#openSession(int)}
 * and wrapping it with ShizukuBinderWrapper. Writing/committing goes through the
 * public PackageInstaller.Session API, which is built from this binder.
 */
public interface IPackageInstallerSession extends IInterface {

    abstract class Stub extends Binder implements IPackageInstallerSession {

        public static IPackageInstallerSession asInterface(IBinder binder) {
            throw new UnsupportedOperationException("stub");
        }
    }
}
