/*
 * Copyright (C) 2007 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.android.notepad;

import android.content.ClipDescription;
import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.UriMatcher;
import android.content.res.AssetFileDescriptor;
import android.content.res.Resources;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteQueryBuilder;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.LiveFolders;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.UnsupportedEncodingException;
import java.util.HashMap;

/**
 * Provides access to a database of notes. Each note has a title, the note
 * itself, a creation date and a modified date.
 * <p>
 * Compatible with API 30+ (PipeDataWriter removed).
 */
public class NotePadProvider extends ContentProvider {

    private static final String TAG = "NotePadProvider";

    private static final String DATABASE_NAME = "note_pad.db";
    /* 数据库版本：3 = 已含时间戳字段 */
    private static final int DATABASE_VERSION = 3;

    private static HashMap<String, String> sNotesProjectionMap;
    private static HashMap<String, String> sLiveFolderProjectionMap;

    /* 用于导出 txt 的投影 */
    private static final String[] READ_NOTE_PROJECTION = new String[]{
            NotePad.Notes._ID,
            NotePad.Notes.COLUMN_NAME_NOTE,
            NotePad.Notes.COLUMN_NAME_TITLE,
    };
    private static final int READ_NOTE_NOTE_INDEX  = 1;
    private static final int READ_NOTE_TITLE_INDEX = 2;

    /* URI 匹配码 */
    private static final int NOTES             = 1;
    private static final int NOTE_ID           = 2;
    private static final int LIVE_FOLDER_NOTES = 3;

    private static final UriMatcher sUriMatcher;
    private DatabaseHelper mOpenHelper;

    /* ========== 静态初始化：URI 匹配 + 投影映射 ========== */
    static {
        sUriMatcher = new UriMatcher(UriMatcher.NO_MATCH);
        sUriMatcher.addURI(NotePad.AUTHORITY, "notes", NOTES);
        sUriMatcher.addURI(NotePad.AUTHORITY, "notes/#", NOTE_ID);
        sUriMatcher.addURI(NotePad.AUTHORITY, "live_folders/notes", LIVE_FOLDER_NOTES);

        sNotesProjectionMap = new HashMap<String, String>();
        sNotesProjectionMap.put(NotePad.Notes._ID, NotePad.Notes._ID);
        sNotesProjectionMap.put(NotePad.Notes.COLUMN_NAME_TITLE, NotePad.Notes.COLUMN_NAME_TITLE);
        sNotesProjectionMap.put(NotePad.Notes.COLUMN_NAME_NOTE, NotePad.Notes.COLUMN_NAME_NOTE);
        // 时间戳列
        sNotesProjectionMap.put(NotePad.Notes.COLUMN_NAME_CREATE_DATE,
                NotePad.Notes.COLUMN_NAME_CREATE_DATE);
        sNotesProjectionMap.put(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE,
                NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE);

        sLiveFolderProjectionMap = new HashMap<String, String>();
        sLiveFolderProjectionMap.put(LiveFolders._ID,
                NotePad.Notes._ID + " AS " + LiveFolders._ID);
        sLiveFolderProjectionMap.put(LiveFolders.NAME,
                NotePad.Notes.COLUMN_NAME_TITLE + " AS " + LiveFolders.NAME);
    }

    /* ====================  DatabaseHelper  ==================== */
    static class DatabaseHelper extends SQLiteOpenHelper {

        DatabaseHelper(Context context) {
            super(context, DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + NotePad.Notes.TABLE_NAME + " ("
                    + NotePad.Notes._ID + " INTEGER PRIMARY KEY,"
                    + NotePad.Notes.COLUMN_NAME_TITLE + " TEXT,"
                    + NotePad.Notes.COLUMN_NAME_NOTE + " TEXT,"
                    + NotePad.Notes.COLUMN_NAME_CREATE_DATE
                    + " INTEGER NOT NULL DEFAULT (strftime('%s','now')),"
                    + NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE
                    + " INTEGER NOT NULL DEFAULT (strftime('%s','now'))"
                    + ");");
        }

        /* 安全升级：忽略已存在的列，防止 duplicate column 崩溃 */
        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 3) {
                safeAddColumn(db, NotePad.Notes.COLUMN_NAME_CREATE_DATE,
                        "INTEGER DEFAULT (strftime('%s','now'))");
                safeAddColumn(db, NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE,
                        "INTEGER DEFAULT (strftime('%s','now'))");
            }
        }

        /* 兼容低版本 SQLite：捕获 “duplicate column name” 异常并跳过 */
        private void safeAddColumn(SQLiteDatabase db, String column, String def) {
            try {
                db.execSQL("ALTER TABLE " + NotePad.Notes.TABLE_NAME +
                        " ADD COLUMN " + column + " " + def);
            } catch (android.database.sqlite.SQLiteException e) {
                // 列已存在，忽略
                Log.w(TAG, "Column " + column + " already exists, skipping");
            }
        }
    }

    /* ====================  Provider 生命周期  ==================== */
    @Override
    public boolean onCreate() {
        mOpenHelper = new DatabaseHelper(getContext());
        return true;
    }

    /* ====================  CRUD ：query / getType / insert / delete / update  ==================== */
    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {

        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(NotePad.Notes.TABLE_NAME);

        switch (sUriMatcher.match(uri)) {
            case NOTES:
                qb.setProjectionMap(sNotesProjectionMap);
                break;
            case NOTE_ID:
                qb.setProjectionMap(sNotesProjectionMap);
                qb.appendWhere(NotePad.Notes._ID + "="
                        + uri.getPathSegments().get(NotePad.Notes.NOTE_ID_PATH_POSITION));
                break;
            case LIVE_FOLDER_NOTES:
                qb.setProjectionMap(sLiveFolderProjectionMap);
                break;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }

        String orderBy = TextUtils.isEmpty(sortOrder)
                ? NotePad.Notes.DEFAULT_SORT_ORDER
                : sortOrder;

        SQLiteDatabase db = mOpenHelper.getReadableDatabase();
        Cursor c = qb.query(db, projection, selection, selectionArgs,
                null, null, orderBy);
        c.setNotificationUri(getContext().getContentResolver(), uri);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        switch (sUriMatcher.match(uri)) {
            case NOTES:
            case LIVE_FOLDER_NOTES:
                return NotePad.Notes.CONTENT_TYPE;
            case NOTE_ID:
                return NotePad.Notes.CONTENT_ITEM_TYPE;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
    }

    /* ==========  关键：用“虚拟机当前时间”生成秒级时间戳  ========== */
    private static long nowEpochSecond() {
        return java.util.Calendar.getInstance().getTimeInMillis() / 1000;
    }

    @Override
    public Uri insert(Uri uri, ContentValues initialValues) {
        if (sUriMatcher.match(uri) != NOTES) {
            throw new IllegalArgumentException("Unknown URI " + uri);
        }

        ContentValues values = (initialValues != null)
                ? new ContentValues(initialValues)
                : new ContentValues();

        /*  秒级时间戳 ← 虚拟机当前时间  */
        long now = nowEpochSecond();

        if (!values.containsKey(NotePad.Notes.COLUMN_NAME_CREATE_DATE)) {
            values.put(NotePad.Notes.COLUMN_NAME_CREATE_DATE, now);
        }
        if (!values.containsKey(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE)) {
            values.put(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE, now);
        }
        if (!values.containsKey(NotePad.Notes.COLUMN_NAME_TITLE)) {
            Resources r = Resources.getSystem();
            values.put(NotePad.Notes.COLUMN_NAME_TITLE,
                    r.getString(android.R.string.untitled));
        }
        if (!values.containsKey(NotePad.Notes.COLUMN_NAME_NOTE)) {
            values.put(NotePad.Notes.COLUMN_NAME_NOTE, "");
        }

        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        long rowId = db.insert(NotePad.Notes.TABLE_NAME,
                NotePad.Notes.COLUMN_NAME_NOTE, values);
        if (rowId > 0) {
            Uri noteUri = ContentUris.withAppendedId(
                    NotePad.Notes.CONTENT_ID_URI_BASE, rowId);
            getContext().getContentResolver().notifyChange(noteUri, null);
            return noteUri;
        }
        throw new SQLException("Failed to insert row into " + uri);
    }

    @Override
    public int delete(Uri uri, String where, String[] whereArgs) {
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        int count;
        String finalWhere;

        switch (sUriMatcher.match(uri)) {
            case NOTES:
                count = db.delete(NotePad.Notes.TABLE_NAME, where, whereArgs);
                break;
            case NOTE_ID:
                finalWhere = NotePad.Notes._ID + "="
                        + uri.getPathSegments().get(NotePad.Notes.NOTE_ID_PATH_POSITION);
                if (where != null) finalWhere += " AND " + where;
                count = db.delete(NotePad.Notes.TABLE_NAME, finalWhere, whereArgs);
                break;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
        getContext().getContentResolver().notifyChange(uri, null);
        return count;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where,
                      String[] whereArgs) {
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();

        /* 秒级时间戳 ← 虚拟机当前时间  */
        values.put(NotePad.Notes.COLUMN_NAME_MODIFICATION_DATE,
                nowEpochSecond());

        int count;
        String finalWhere;
        switch (sUriMatcher.match(uri)) {
            case NOTES:
                count = db.update(NotePad.Notes.TABLE_NAME, values, where, whereArgs);
                break;
            case NOTE_ID:
                finalWhere = NotePad.Notes._ID + "="
                        + uri.getPathSegments().get(NotePad.Notes.NOTE_ID_PATH_POSITION);
                if (where != null) finalWhere += " AND " + where;
                count = db.update(NotePad.Notes.TABLE_NAME, values, finalWhere, whereArgs);
                break;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
        getContext().getContentResolver().notifyChange(uri, null);
        return count;
    }

    /* ====================  导出 txt 功能（API 30 兼容实现）  ==================== */
    private static final ClipDescription NOTE_STREAM_TYPES = new ClipDescription(null,
            new String[]{ClipDescription.MIMETYPE_TEXT_PLAIN});

    @Override
    public String[] getStreamTypes(Uri uri, String mimeTypeFilter) {
        switch (sUriMatcher.match(uri)) {
            case NOTES:
            case LIVE_FOLDER_NOTES:
                return null;
            case NOTE_ID:
                return NOTE_STREAM_TYPES.filterMimeTypes(mimeTypeFilter);
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
    }

    @Override
    public AssetFileDescriptor openTypedAssetFile(Uri uri, String mimeTypeFilter,
                                                  Bundle opts) throws FileNotFoundException {
        String[] types = getStreamTypes(uri, mimeTypeFilter);
        if (types == null) {
            return super.openTypedAssetFile(uri, mimeTypeFilter, opts);
        }

        Cursor c = query(uri, READ_NOTE_PROJECTION, null, null, null);
        if (c == null || !c.moveToFirst()) {
            if (c != null) c.close();
            throw new FileNotFoundException("Unable to query " + uri);
        }

        try {
            File tmp = File.createTempFile("note", ".txt", getContext().getCacheDir());
            try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                    new FileOutputStream(tmp), "UTF-8"))) {
                pw.println(c.getString(READ_NOTE_TITLE_INDEX));
                pw.println("");
                pw.println(c.getString(READ_NOTE_NOTE_INDEX));
            }
            c.close();

            return new AssetFileDescriptor(
                    ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY),
                    0, AssetFileDescriptor.UNKNOWN_LENGTH);
        } catch (IOException e) {
            throw new FileNotFoundException("Failed to write note: " + e);
        }
    }

    /* 测试辅助 */
    DatabaseHelper getOpenHelperForTest() {
        return mOpenHelper;
    }
}