package com.liskovsoft.sharedutils.helpers;

import android.content.Context;
import androidx.annotation.Nullable;
import com.liskovsoft.sharedutils.mylogger.Log;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** The parts of the engine's FileHelpers (SharedModules, MIT) that YouTube uses on a computer: no Android screens or packages. */
public final class FileHelpers {
    private static final String TAG = FileHelpers.class.getSimpleName();

    //public static File getCacheDir(Context context) {
    //    // Android 6.0 fix (providers not supported)
    //    File cacheDir = getExternalCacheDir(context);
    //
    //    if (cacheDir == null) {
    //        // Android 7.0 and above (supports install from internal dirs)
    //        cacheDir = getInternalCacheDir(context);
    //    }
    //
    //    return cacheDir;
    //}

    public static File getCacheDir(Context context) {
        if (context == null) {
            return null;
        }

        return context.getCacheDir();
    }

    public static File getFilesDir(Context context) {
        if (context == null) {
            return null;
        }

        return context.getFilesDir();
    }

    public static File getExternalFilesDir(Context context) {
        if (context == null) {
            return null;
        }

        File filesDir = context.getExternalFilesDir(null);

        if (filesDir == null || !filesDir.canWrite()) {
            // No storage, try to use internal one
            filesDir = getExternalStorageDirectory("files");
        }

        return filesDir;
    }

    private static File getExternalStorageDirectory(String subdir) {
        if (subdir == null || subdir.isEmpty()) {
            return null;
        }

        File rootDir = com.liskovsoft.sharedutils.prefs.GlobalPreferences.context().getFilesDir();

        if (rootDir == null || !rootDir.canWrite()) {
            return null;
        }

        File storagePath = new File(rootDir, subdir);

        if (!storagePath.exists()) {
            storagePath.mkdirs();
        }

        return storagePath;
    }

    public static File getBackupDir(Context context) {
        return new File(com.liskovsoft.sharedutils.prefs.GlobalPreferences.context().getFilesDir(), String.format("data/%s", context.getPackageName()));
    }

    /**
     * NOTE: App should have permission to access device storage
     */
    public static boolean isEmpty(File dir) {
        return dir == null || listFileTree(dir).isEmpty();
    }

    /**
     * NOTE: App should have permission to access device storage
     */
    public static Collection<File> listFileTree(File dir) {
        Set<File> fileTree = new HashSet<>();

        if (dir == null) {
            return fileTree;
        }

        File[] files = dir.listFiles();

        if (files == null) {
            return fileTree;
        }

        for (File entry : files) {
            if (entry.isFile()) {
                fileTree.add(entry);
            } else {
                fileTree.addAll(listFileTree(entry));
            }
        }

        return fileTree;
    }

    public static boolean delete(String filePath) {
        return filePath != null && delete(new File(filePath));
    }

    public static boolean delete(File sourceLocation) {
        return deleteRecursive(sourceLocation, true);
    }

    private static boolean deleteRecursive(File sourceLocation, boolean deleteRoot) {
        return deleteRecursive(sourceLocation, deleteRoot, 0);
    }

    /**
     * Use level to prevent StackOverflowError
     */
    private static boolean deleteRecursive(File sourceLocation, boolean deleteRoot, int level) {
        if (sourceLocation != null && sourceLocation.isDirectory()) {
            String[] children = sourceLocation.list();
            if (children != null && level < 10) { // Android 4.4 fix, prevent stack overflow
                for (String child : children) {
                    boolean success = deleteRecursive(new File(sourceLocation, child), true, level + 1);
                    if (!success) {
                        return false;
                    }
                }
            }
            return !deleteRoot || deleteSafe(sourceLocation);
        } else if (sourceLocation != null && sourceLocation.isFile()) {
            return deleteSafe(sourceLocation);
        } else {
            return false;
        }
    }

    private static boolean deleteSafe(File file) {
        try {
            return file.delete();
        } catch (Exception ex) {
            return true;
        }
    }

    public static void deleteByPrefix(File directory, String prefix) {
        if (directory == null) {
            return;
        }

        File[] files = directory.listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file != null && file.isDirectory()) {
                deleteByPrefix(file, prefix);
            } else if (file != null && file.isFile() && file.getName().startsWith(prefix)) {
                file.delete();
            }
        }
    }

    /**
     * Atomic write: the data goes to a temp file first, which then replaces the destination.<br/>
     * The destination is never left empty or partially written (e.g. power loss or process kill in the middle of the write).
     */
    public static void streamToFile(InputStream is, File destination) {
        if (is == null || destination == null) {
            return;
        }

        FileOutputStream fos = null;
        File tempFile = new File(destination.getPath() + ".tmp");
        boolean written = false;

        try {
            if (destination.getParentFile() != null) {
                destination.getParentFile().mkdirs(); // create dirs tree
            }

            fos = new FileOutputStream(tempFile);

            byte[] buffer = new byte[1024];
            int len1;
            while ((len1 = is.read(buffer)) != -1) {
                fos.write(buffer, 0, len1);
            }

            fos.flush();
            fos.getFD().sync(); // the data should be on the disk before the rename
            written = true;
        } catch (FileNotFoundException ex) {
            Log.e(TAG, "Open file failed: Seemed EACCES (Permission denied): %s", ex.getMessage());
        } catch (IOException ex) {
            ex.printStackTrace();
            Log.e(TAG, ex.getMessage());
        } finally {
            closeStream(fos);
            closeStream(is);
        }

        if (!written) {
            tempFile.delete(); // keep the old content of the destination
            return;
        }

        // On Android (POSIX) the rename atomically replaces the existing destination
        if (!tempFile.renameTo(destination)) {
            // Fallback for file systems that don't replace on rename
            destination.delete();

            if (!tempFile.renameTo(destination)) {
                Log.e(TAG, "Unable to rename %s to %s", tempFile.getName(), destination.getName());
                tempFile.delete();
            }
        }
    }

    public static void stringToFile(String is, File destination) {
        streamToFile(toStream(is), destination);
    }

    public static String toString(InputStream in) {
        try {
            int bufsize = 8196;
            char[] cbuf = new char[bufsize];
            StringBuilder buf = new StringBuilder(bufsize);
            InputStreamReader reader = new InputStreamReader(in, "UTF-8");

            int readBytes;
            while ((readBytes = reader.read(cbuf, 0, bufsize)) != -1) {
                buf.append(cbuf, 0, readBytes);
            }

            return buf.toString();
        } catch (IOException e) {
            e.printStackTrace();
            Log.e(TAG, e.getMessage());
        }

        return null;
    }

    ///**
    // * Converts with respect to charset encoding.<br/>
    // * More optimized than alt method below?<br/>
    // * https://stackoverflow.com/questions/309424/how-do-i-read-convert-an-inputstream-into-a-string-in-java
    // */
    //public static String toString(InputStream content) {
    //    if (content == null) {
    //        return null;
    //    }
    //
    //    String result = null;
    //
    //    try {
    //        result = IOUtils.toString(content, "UTF-8");
    //        content.close();
    //    } catch (IOException e) {
    //        e.printStackTrace();
    //        Log.d(TAG, e.getMessage());
    //    }
    //
    //    return result;
    //}

    ///**
    // * Converts with respect to charset encoding.<br/>
    // * Use alt methods carefully.<br/>
    // * https://stackoverflow.com/questions/309424/how-do-i-read-convert-an-inputstream-into-a-string-in-java
    // */
    //public static String toStringAlt(InputStream content) {
    //    if (content == null) {
    //        return null;
    //    }
    //
    //    String result = null;
    //    try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
    //        BufferedInputStream bis = new BufferedInputStream(content);
    //        byte[] buffer = new byte[1024];
    //        int length;
    //        while ((length = bis.read(buffer)) != -1) {
    //            outputStream.write(buffer, 0, length);
    //        }
    //        // StandardCharsets.UTF_8.name() > JDK 7
    //        result = outputStream.toString("UTF-8");
    //        bis.close();
    //    } catch (IOException e) {
    //        e.printStackTrace();
    //        Log.d(TAG, e.getMessage());
    //    }
    //
    //    return result;
    //}

    //public static String toStringEfficient(InputStream content) {
    //    if (content == null) {
    //        return null;
    //    }
    //
    //    StringBuilder sb = new StringBuilder();
    //
    //    try (BufferedReader in
    //            = new BufferedReader(new InputStreamReader(content, "UTF-8"))) {
    //        char[] buffer = new char[1024];
    //
    //        while (in.read(buffer) != -1) {
    //            sb.append(buffer);
    //        }
    //    } catch (IOException e) {
    //        e.printStackTrace();
    //        Log.d(TAG, e.getMessage());
    //    }
    //
    //    return sb.toString();
    //}

    //public static String toStringOld(InputStream content) {
    //    if (content == null) {
    //        return null;
    //    }
    //
    //    Scanner s = new Scanner(content, "UTF-8").useDelimiter("\\A");
    //    String result = s.hasNext() ? s.next() : "";
    //
    //    s.close();
    //
    //    return result;
    //}

    public static InputStream toStream(String content) {
        if (content == null) {
            return null;
        }

        return new ByteArrayInputStream(content.getBytes(Charset.forName("UTF8")));
    }

    public static void closeStream(Closeable fos) {
        try {
            if (fos != null) {
                fos.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void ensureFileExists(File file) {
        if (file == null) {
            return;
        }

        try {
            if (!file.exists()) {
                if (file.isDirectory()) {
                    file.mkdirs();
                } else {
                    file.getParentFile().mkdirs();
                }

                file.createNewFile();
            }
        } catch (IOException e) {
            Log.d(TAG, "ensureFileExists: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Nullable
    public static String getFileContents(File source) {
        if (source == null || !source.exists()) {
            return null;
        }

        String result = null;
        try {
            result = toString(new FileInputStream(source));
        } catch (FileNotFoundException e) {
            Log.e(TAG, "File not found: %s", source.getAbsolutePath());
        }
        return result;
    }
}
