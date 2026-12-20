package org.pranagrid.allocation.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Signs and verifies audit checkpoints using Ed25519 digital signatures (Java 21 stdlib).
 * In production, supply a persistent KMS/secret-managed PKCS#8 private key via env var.
 */
@Component
public class AuditSigner {

    public static final String ALGORITHM = "Ed25519";
    private static final Logger log = LoggerFactory.getLogger(AuditSigner.class);

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final String keyId;

    public AuditSigner(
            @Value("${pranagrid.audit.ed25519-private-key-base64:}") String privateKeyBase64,
            @Value("${pranagrid.audit.ed25519-public-key-base64:}") String publicKeyBase64,
            @Value("${pranagrid.audit.ed25519-key-id:local-dev-ed25519-v1}") String keyId) {
        this.keyId = keyId;
        try {
            if (privateKeyBase64 != null && !privateKeyBase64.isBlank()) {
                if (publicKeyBase64 == null || publicKeyBase64.isBlank()) {
                    throw new IllegalStateException(
                            "AUDIT_ED25519_PUBLIC_KEY_BASE64 must be set when AUDIT_ED25519_PRIVATE_KEY_BASE64 is configured");
                }
                KeyFactory kf = KeyFactory.getInstance(ALGORITHM);
                this.privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKeyBase64.trim())));
                this.publicKey = kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyBase64.trim())));
            } else {
                KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITHM);
                KeyPair kp = kpg.generateKeyPair();
                this.privateKey = kp.getPrivate();
                this.publicKey = kp.getPublic();
                log.warn("Generated ephemeral Ed25519 keypair (keyId={}) for local dev audit checkpoints. "
                        + "Do not use ephemeral keys in production.", keyId);
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize Ed25519 AuditSigner", e);
        }
    }

    public static String checkpointMessage(long fromSeqNo, long toSeqNo, long recordCount, String tipHash) {
        return "pranagrid-checkpoint:" + fromSeqNo + ":" + toSeqNo + ":" + recordCount + ":" + tipHash;
    }

    public String sign(String message) {
        try {
            Signature sig = Signature.getInstance(ALGORITHM);
            sig.initSign(privateKey);
            sig.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sig.sign());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign audit checkpoint", e);
        }
    }

    public boolean verify(String message, String signatureBase64, String publicKeyBase64) {
        try {
            byte[] pubBytes = Base64.getDecoder().decode(publicKeyBase64);
            PublicKey pub = KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(pubBytes));
            byte[] sigBytes = Base64.getDecoder().decode(signatureBase64);
            Signature sig = Signature.getInstance(ALGORITHM);
            sig.initVerify(pub);
            sig.update(message.getBytes(StandardCharsets.UTF_8));
            return sig.verify(sigBytes);
        } catch (Exception e) {
            return false;
        }
    }

    public String getPublicKeyBase64() {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    public String getKeyId() {
        return keyId;
    }
}
