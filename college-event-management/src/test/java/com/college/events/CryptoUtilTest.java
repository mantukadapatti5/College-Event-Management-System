package com.college.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.college.events.util.CryptoUtil;

/** Tests for the payment signature maths. Run with:  mvn test */
class CryptoUtilTest {

    @Test
    void hmacMatchesKnownTestVector() {
        // Well-known HMAC-SHA256 example (Wikipedia)
        String result = CryptoUtil.hmacSha256Hex("key", "The quick brown fox jumps over the lazy dog");
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8", result);
    }

    @Test
    void validPaymentSignatureIsAccepted() {
        // Razorpay signs  order_id|payment_id  with the secret key
        String secret = "my_test_secret";
        String signature = CryptoUtil.hmacSha256Hex(secret, "order_ABC123|pay_XYZ789");
        String recalculated = CryptoUtil.hmacSha256Hex(secret, "order_ABC123|pay_XYZ789");
        assertTrue(CryptoUtil.constantTimeEquals(signature, recalculated));
    }

    @Test
    void tamperedPaymentIdIsRejected() {
        String secret = "my_test_secret";
        String signature = CryptoUtil.hmacSha256Hex(secret, "order_ABC123|pay_XYZ789");
        // attacker sends a different payment id with the old signature
        String forged = CryptoUtil.hmacSha256Hex(secret, "order_ABC123|pay_OTHER");
        assertFalse(CryptoUtil.constantTimeEquals(signature, forged));
    }

    @Test
    void wrongSecretIsRejected() {
        String good = CryptoUtil.hmacSha256Hex("real_secret", "order_1|pay_1");
        String fake = CryptoUtil.hmacSha256Hex("guessed_secret", "order_1|pay_1");
        assertFalse(CryptoUtil.constantTimeEquals(good, fake));
    }

    @Test
    void nullSignatureIsRejected() {
        assertFalse(CryptoUtil.constantTimeEquals("abc", null));
        assertFalse(CryptoUtil.constantTimeEquals(null, "abc"));
    }
}
