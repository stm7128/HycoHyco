package com.github.stm7128.hycohyco.data.update;

import android.os.ParcelFileDescriptor;

interface IApkInstallUserService {
    void destroy() = 16777114;
    // 旧サービスへ検証なしで転送しないよう、トランザクション番号を分ける。
    String installApk(in ParcelFileDescriptor pfd, long sizeBytes, in byte[] expectedDigest) = 2;
}
