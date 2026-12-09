package com.github.stm7128.hycohyco.data.update;

import android.os.ParcelFileDescriptor;

interface IApkInstallUserService {
    void destroy() = 16777114;
    String installApk(in ParcelFileDescriptor pfd, long sizeBytes) = 1;
}
