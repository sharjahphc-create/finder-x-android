package com.finderx.app.data.local;

import android.os.ParcelFileDescriptor;

interface IShizukuFileService {
    void destroy() = 16777114;
    int getUid() = 1;
    String listDirectoryJson(String path, boolean showHidden) = 2;
    boolean exists(String path) = 3;
    boolean isDirectory(String path) = 4;
    boolean mkdirs(String path) = 5;
    boolean createEmptyFile(String path) = 6;
    boolean rename(String srcPath, String destPath) = 7;
    boolean deletePath(String path) = 8;
    boolean copyInternal(String srcPath, String destPath, boolean isMove) = 9;
    boolean readFileToFd(String srcPath, in ParcelFileDescriptor destFd) = 10;
    boolean writeFdToFile(in ParcelFileDescriptor srcFd, String destPath) = 11;
    String getFileInfoJson(String path) = 12;
}
