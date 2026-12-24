package com.zjc.demo.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.Signature;
import java.util.Base64;
import javax.crypto.Cipher;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

/**
 * SM2 非对称加解密与签名工具，国密椭圆曲线公钥算法（GB/T 32918）。
 *
 * <p>
 * 两类用途：签名验签用私钥签名、公钥验证，证明数据来源与完整性；加解密用公钥加密、私钥解密，
 * 适合在不可信通道上传递密钥这类短数据。
 *
 * <p>
 * 与 RSA 受模数限制不同，SM2 采用基于密钥派生的方案，加密长度没有硬性上限。但非对称加密的
 * 计算开销远高于对称加密，拿它加密大段数据并不划算：通行做法是用 SM2 加密一个随机生成的
 * SM4 密钥，再用该密钥加密正文，兼顾密钥分发的安全性与大数据的加解密效率。
 *
 * <p>
 * 密文格式为 BC 默认的 C1C3C2。与外部系统对接时需确认对方用同一格式，
 * 部分老实现仍在使用 C1C2C3，格式不一致会解密失败。
 *
 * @author jiancai.zhong
 */
public final class Sm2Util {

    static {
        // 国密算法不在 JDK 自带提供者里，必须先注册 Bouncy Castle；重复注册会被忽略
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    /**
     * SM2 密钥对与加密算法的 JCE 名称。
     */
    private static final String ALGORITHM = "SM2";

    /**
     * 签名算法名：SM3 摘要 + SM2 签名。
     */
    private static final String SIGN_ALGORITHM = "SM3withSM2";

    private Sm2Util() {
    }

    /**
     * 生成一对 SM2 密钥。
     *
     * @return 密钥对，公钥用于加密与验签，私钥用于解密与签名
     * @throws IllegalStateException 生成失败
     */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(ALGORITHM,
                    BouncyCastleProvider.PROVIDER_NAME);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM2 密钥对生成失败", e);
        }
    }

    /**
     * 用公钥加密。
     *
     * @param plainText 明文
     * @param publicKey 接收方公钥
     * @return Base64 编码的密文
     * @throws IllegalArgumentException 明文为 {@code null}
     * @throws IllegalStateException    加密失败
     */
    public static String encrypt(String plainText, PublicKey publicKey) {
        if (plainText == null) {
            throw new IllegalArgumentException("明文不能为 null");
        }
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM, BouncyCastleProvider.PROVIDER_NAME);
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM2 加密失败", e);
        }
    }

    /**
     * 用私钥解密。
     *
     * @param cipherText Base64 编码的密文
     * @param privateKey 接收方私钥
     * @return 明文
     * @throws IllegalStateException 解密失败，密钥不符或密文格式不一致
     */
    public static String decrypt(String cipherText, PrivateKey privateKey) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM, BouncyCastleProvider.PROVIDER_NAME);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(cipherText));
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM2 解密失败，请确认密钥与密文格式匹配", e);
        }
    }

    /**
     * 用私钥对数据签名。
     *
     * @param data       待签名内容
     * @param privateKey 签名私钥
     * @return Base64 编码的签名值
     * @throws IllegalStateException 签名失败
     */
    public static String sign(String data, PrivateKey privateKey) {
        try {
            Signature signature = Signature.getInstance(SIGN_ALGORITHM, BouncyCastleProvider.PROVIDER_NAME);
            signature.initSign(privateKey);
            signature.update(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM2 签名失败", e);
        }
    }

    /**
     * 用公钥验证签名。
     *
     * @param data              原始内容
     * @param signatureBase64   Base64 编码的签名值
     * @param publicKey         签名方公钥
     * @return 验签通过返回 {@code true}
     * @throws IllegalStateException 验签过程本身出错
     */
    public static boolean verify(String data, String signatureBase64, PublicKey publicKey) {
        try {
            Signature signature = Signature.getInstance(SIGN_ALGORITHM, BouncyCastleProvider.PROVIDER_NAME);
            signature.initVerify(publicKey);
            signature.update(data.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM2 验签失败", e);
        }
    }
}
