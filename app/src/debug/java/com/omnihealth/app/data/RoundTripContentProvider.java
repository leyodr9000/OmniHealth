package com.omnihealth.app.data;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** Debug-only private provider exposing one fixed cache file for URI integration tests. */
public final class RoundTripContentProvider extends ContentProvider {
    public static final String AUTHORITY = "com.omnihealth.app.studio.test.roundtrip";
    public static final String PATH = "/archive";
    public static final String FILE_NAME = "saf-roundtrip-test.bin";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + PATH);

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!AUTHORITY.equals(uri.getAuthority()) || !PATH.equals(uri.getPath())) {
            throw new FileNotFoundException("Unsupported test document URI");
        }
        File target = new File(getContext().getCacheDir(), FILE_NAME);
        if ("wt".equals(mode)) {
            return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE | ParcelFileDescriptor.MODE_WRITE_ONLY);
        }
        if ("r".equals(mode)) return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
        throw new FileNotFoundException("Unsupported test provider mode: " + mode);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    @Override public String getType(Uri uri) { return "application/octet-stream"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
}

