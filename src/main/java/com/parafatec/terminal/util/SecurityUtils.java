package com.parafatec.terminal.util;

import android.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

public class SecurityUtils {
    // Chave placeholder apenas para demonstração; em produção deve ser injetada externamente ou via Keystore
    private static final byte[] KEY = "DEMO_ONLY_16BYTE".getBytes(); 
    
    public static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            SecretKeySpec secretKey = new SecretKeySpec(KEY, "AES");
            Cipher cipher = Cipher.getInstance("AES");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);
            byte[] encrypted = cipher.doFinal(plain.getBytes("UTF-8"));
            return Base64.encodeToString(encrypted, Base64.NO_WRAP);
        } catch (Exception e) {
            return plain; // Gradação caso haja erro de Provider de criptografia
        }
    }
    
    public static String decrypt(String encrypted) {
        if (encrypted == null || encrypted.isEmpty()) return "";
        try {
            SecretKeySpec secretKey = new SecretKeySpec(KEY, "AES");
            Cipher cipher = Cipher.getInstance("AES");
            cipher.init(Cipher.DECRYPT_MODE, secretKey);
            byte[] decrypted = cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP));
            return new String(decrypted, "UTF-8");
        } catch (Exception e) {
            return encrypted; // Retornará a própria string se for texto limpo mal lido
        }
    }
}
