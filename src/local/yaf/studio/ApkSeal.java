package local.yaf.studio;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.util.*;
import java.security.*;
import java.security.cert.X509Certificate;

final class ApkSeal {
    static void sign(File source,File target,PrivateKey key,X509Certificate cert)throws Exception{
        Workspace.check();
        ApkSigner.SignerConfig signer=new ApkSigner.SignerConfig.Builder("YafStudio",key,Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(signer))
            .setInputApk(source).setOutputApk(target).setMinSdkVersion(29)
            .setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(false)
            .setV4SigningEnabled(false).setOtherSignersSignaturesPreserved(false)
            .setAlignmentPreserved(true).setLibraryPageAlignmentBytes(16384).build().sign();
        Workspace.check();
        ApkVerifier.Result result=new ApkVerifier.Builder(target).setMinCheckedPlatformVersion(29).build().verify();
        if(!result.isVerified()||!result.isVerifiedUsingV2Scheme()||result.getSignerCertificates().size()!=1||
            !Arrays.equals(cert.getEncoded(),result.getSignerCertificates().get(0).getEncoded()))
            throw new IOException("Подпись не прошла проверку");
    }
}
