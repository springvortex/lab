package com.zjc.demo.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

/**
 * SM4 对称加解密工具，国密分组密码算法（GB/T 32907）。
 *
 * <p>
 * 采用 GCM 工作模式：除保密性外还提供完整性校验，密文被篡改会在解密时报错，不像 CBC 那样
 * 改一个字节只毁掉一个分组。每次加密生成随机 IV 并与密文一起 Base64 存放，
 * 因此同样的明文每次加密结果都不同，不能靠比对密文判断内容是否相同。
 *
 * <p>
 * 密钥固定 16 字节（128 位），配置里用 Base64 字符串表示，生成方式见 {@link #generateKey()}。
 *
 * @author jiancai.zhong
 */
public final class Sm4Util {

    static {
        // 国密算法不在 JDK 自带提供者里，必须先注册 Bouncy Castle；重复注册会被忽略
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    /**
     * 加密变换名：SM4 + GCM + 无填充（GCM 自带认证标签，不需要填充）。
     */
    private static final String TRANSFORMATION = "SM4/GCM/NoPadding";

    /**
     * 密钥算法名。
     */
    private static final String KEY_ALGORITHM = "SM4";

    /**
     * 密钥长度（字节），SM4 固定 128 位。
     */
    private static final int KEY_LENGTH = 16;

    /**
     * GCM 的 IV 长度（字节），12 字节是 GCM 的推荐值。
     */
    private static final int GCM_IV_LENGTH = 12;

    /**
     * GCM 认证标签长度（位）。
     */
    private static final int GCM_TAG_LENGTH = 128;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private Sm4Util() {
    }

    /**
     * 生成一个符合长度要求的随机 SM4 密钥。
     *
     * @return Base64 编码的密钥
     */
    public static String generateKey() {
        byte[] key = new byte[KEY_LENGTH];
        SECURE_RANDOM.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    /**
     * 加密字符串。
     *
     * @param plainText 明文
     * @param base64Key Base64 编码的 16 字节密钥
     * @return Base64 编码的密文，前 12 字节为 IV，紧随其后是密文与认证标签
     * @throws IllegalArgumentException 明文为空或密钥长度非法
     * @throws IllegalStateException    加密失败
     */
    public static String encrypt(String plainText, String base64Key) {
        if (plainText == null) {
            throw new IllegalArgumentException("明文不能为 null");
        }
        byte[] key = decodeKey(base64Key);
        byte[] iv = new byte[GCM_IV_LENGTH];
        SECURE_RANDOM.nextBytes(iv);

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION, BouncyCastleProvider.PROVIDER_NAME);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, KEY_ALGORITHM),
                    new GCMParameterSpec(GCM_TAG_LENGTH, iv));

            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            // IV 前置存放，解密时从头部切出，不必额外维护一列
            ByteBuffer buffer = ByteBuffer.allocate(iv.length + encrypted.length);
            buffer.put(iv).put(encrypted);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM4 加密失败", e);
        }
    }

    /**
     * 解密字符串。
     *
     * @param cipherText Base64 编码的密文
     * @param base64Key  Base64 编码的 16 字节密钥
     * @return 明文
     * @throws IllegalArgumentException 密文长度非法或密钥长度非法
     * @throws IllegalStateException    解密失败（密钥不符或密文被篡改）
     */
    public static String decrypt(String cipherText, String base64Key) {
        byte[] key = decodeKey(base64Key);
        byte[] raw = Base64.getDecoder().decode(cipherText);
        if (raw.length <= GCM_IV_LENGTH) {
            throw new IllegalArgumentException("SM4 密文长度非法，不足以容纳 IV");
        }

        byte[] iv = Arrays.copyOfRange(raw, 0, GCM_IV_LENGTH);
        byte[] encrypted = Arrays.copyOfRange(raw, GCM_IV_LENGTH, raw.length);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION, BouncyCastleProvider.PROVIDER_NAME);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, KEY_ALGORITHM),
                    new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SM4 解密失败，密钥不符或密文已被篡改", e);
        }
    }

    /**
     * 解析并校验 Base64 密钥。
     *
     * @param base64Key Base64 编码的密钥
     * @return 16 字节密钥
     * @throws IllegalArgumentException 密钥为空或长度不符
     */
    private static byte[] decodeKey(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalArgumentException("SM4 密钥不能为空");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("SM4 密钥必须是合法的 Base64 字符串", e);
        }
        if (key.length != KEY_LENGTH) {
            throw new IllegalArgumentException(
                    "SM4 密钥必须是 " + KEY_LENGTH + " 字节（128 位），当前为 " + key.length + " 字节");
        }
        return key;
    }
}
