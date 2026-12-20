package org.pranagrid.allocation.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuditSignerTest {

    @Test
    void signsAndVerifiesEd25519CheckpointMessages() {
        AuditSigner signer = new AuditSigner("", "", "test-key");
        String msg = AuditSigner.checkpointMessage(1, 5, 5, "abc123");
        String sig = signer.sign(msg);

        assertTrue(signer.verify(msg, sig, signer.getPublicKeyBase64()));
        assertFalse(signer.verify(msg + "-tampered", sig, signer.getPublicKeyBase64()));

        AuditSigner other = new AuditSigner("", "", "other-key");
        assertFalse(signer.verify(msg, sig, other.getPublicKeyBase64()));
    }
}
