package cardpotli.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.ProxyFileDescriptorCallback;
import android.os.storage.StorageManager;
import android.system.ErrnoException;
import android.system.OsConstants;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A storage app that fails on purpose. The first part of the path says how, the second is the file,
 * which is the same for every kind of failure. In Java, because the test APK runs this in its own
 * process, where the Kotlin library is missing.
 */
public class FaultyDocuments extends ContentProvider {
    private static final List<ParcelFileDescriptor> neverClosed = new ArrayList<>();

    @Override
    public boolean onCreate() {
        return true;
    }

    private File file(Uri uri) {
        return new File(getContext().getFilesDir(), uri.getPathSegments().get(1));
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String fault = uri.getPathSegments().get(0);
        File file = file(uri);
        try {
            return mode.contains("w") ? openForWriting(fault, file, mode) : openForReading(fault, file);
        } catch (FileNotFoundException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private ParcelFileDescriptor openForWriting(String fault, File file, String mode) throws IOException {
        switch (fault) {
            case "refuses":
                throw new SecurityException("Refused on purpose");
            case "only-w":
                if (!mode.equals("w")) throw new IllegalArgumentException("Unknown mode");
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode("wt"));
            case "forgets":
                return ParcelFileDescriptor.open(new File(getContext().getCacheDir(), "lost"), ParcelFileDescriptor.parseMode("wt"));
            case "keeps-tail":
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode("rw"));
            case "hangs-up": {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                pipe[0].close();
                return pipe[1];
            }
            case "slow": {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                new Thread(() -> storeLater(pipe[0], file)).start();
                return pipe[1];
            }
            case "full":
                return fullDisk();
            default:
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
        }
    }

    private ParcelFileDescriptor openForReading(String fault, File file) throws IOException {
        if (!file.exists()) throw new FileNotFoundException();
        byte[] bytes = Files.readAllBytes(file.toPath());
        switch (fault) {
            case "short":
                return pipeWith(bytes.length == 0 ? bytes : Arrays.copyOf(bytes, bytes.length - 1), false);
            case "changes":
                if (bytes.length > 0) bytes[bytes.length / 2] ^= 1;
                return pipeWith(bytes, false);
            case "endless":
                return pipeWith(new byte[8192], true);
            case "hangs": {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                neverClosed.add(pipe[1]);
                return pipe[0];
            }
            default:
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }

    private static ParcelFileDescriptor pipeWith(byte[] bytes, boolean endless) throws IOException {
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        new Thread(() -> {
            try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                do out.write(bytes); while (endless);
            } catch (IOException ignored) {
                // The reader has seen enough.
            }
        }).start();
        return pipe[0];
    }

    private static void storeLater(ParcelFileDescriptor source, File file) {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(source)) {
            byte[] bytes = in.readAllBytes();
            Thread.sleep(2000);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(bytes);
            }
        } catch (IOException | InterruptedException ignored) {
            // Then the file stays empty, which the app must notice.
        }
    }

    private ParcelFileDescriptor fullDisk() throws IOException {
        HandlerThread thread = new HandlerThread("full");
        thread.start();
        return getContext().getSystemService(StorageManager.class).openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_WRITE_ONLY,
            new ProxyFileDescriptorCallback() {
                @Override
                public long onGetSize() {
                    return 0;
                }

                @Override
                public int onWrite(long offset, int size, byte[] data) throws ErrnoException {
                    throw new ErrnoException("write", OsConstants.ENOSPC);
                }

                @Override
                public void onRelease() {
                    thread.quitSafely();
                }
            },
            new Handler(thread.getLooper()));
    }

    /** What DocumentsContract.deleteDocument() calls. */
    @Override
    public Bundle call(String method, String argument, Bundle extras) {
        if (!method.equals("android:deleteDocument")) return null;
        file(extras.getParcelable("uri", Uri.class)).delete();
        return Bundle.EMPTY;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "application/octet-stream";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        return 0;
    }
}
