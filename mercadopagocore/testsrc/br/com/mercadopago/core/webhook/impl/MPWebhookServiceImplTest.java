package br.com.mercadopago.core.webhook.impl;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.Before;
import org.junit.Test;

import de.hybris.bootstrap.annotations.UnitTest;

/**
 * Unit tests for the webhook HMAC signature verification
 * ({@link MPWebhookServiceImpl#verifySignature}).
 *
 * <p>{@code verifySignature} is pure logic with no servicelayer dependencies, so
 * it is exercised directly. Tests cover: a valid signature is accepted, a
 * tampered HMAC is rejected, a timestamp outside the tolerance window (replay)
 * is rejected, a malformed header is rejected, and validation-disabled returns
 * true.</p>
 */
@UnitTest
public class MPWebhookServiceImplTest
{
	private static final String SECRET = "wh-secret-dummy-1234567890";
	private static final String DATA_ID = "123456";
	private static final String REQUEST_ID = "req-abc-1";

	private MPWebhookServiceImpl service;

	@Before
	public void setUp()
	{
		service = new MPWebhookServiceImpl();
		service.setWebhookSecret(SECRET);
		service.setSignatureValidationEnabled(true);
		service.setToleranceSeconds(300);
	}

	/** Replicates the server-side manifest + HMAC so the test builds a genuine signature. */
	private static String sign(final String dataId, final String requestId, final long ts) throws Exception
	{
		final String manifest = String.format("id:%s;request-id:%s;ts:%s;", dataId, requestId, Long.toString(ts));
		final Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		final byte[] raw = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
		final StringBuilder sb = new StringBuilder(raw.length * 2);
		for (final byte b : raw)
		{
			sb.append(Character.forDigit((b >> 4) & 0xF, 16));
			sb.append(Character.forDigit(b & 0xF, 16));
		}
		return sb.toString();
	}

	@Test
	public void acceptsValidSignature() throws Exception
	{
		final long ts = System.currentTimeMillis() / 1000L;
		final String header = "ts=" + ts + ",v1=" + sign(DATA_ID, REQUEST_ID, ts);
		assertTrue(service.verifySignature(header, REQUEST_ID, DATA_ID, "{}"));
	}

	@Test
	public void rejectsTamperedSignature() throws Exception
	{
		final long ts = System.currentTimeMillis() / 1000L;
		final String good = sign(DATA_ID, REQUEST_ID, ts);
		// Flip the last hex char to tamper with the HMAC.
		final char last = good.charAt(good.length() - 1);
		final char flipped = last == '0' ? '1' : '0';
		final String tampered = good.substring(0, good.length() - 1) + flipped;
		final String header = "ts=" + ts + ",v1=" + tampered;
		assertFalse(service.verifySignature(header, REQUEST_ID, DATA_ID, "{}"));
	}

	@Test
	public void rejectsStaleTimestampOutsideToleranceWindow() throws Exception
	{
		final long staleTs = (System.currentTimeMillis() / 1000L) - 10_000L; // ~2.7h old
		final String header = "ts=" + staleTs + ",v1=" + sign(DATA_ID, REQUEST_ID, staleTs);
		assertFalse(service.verifySignature(header, REQUEST_ID, DATA_ID, "{}"));
	}

	@Test
	public void rejectsMalformedHeader()
	{
		assertFalse(service.verifySignature("garbage-without-kv", REQUEST_ID, DATA_ID, "{}"));
		assertFalse(service.verifySignature("", REQUEST_ID, DATA_ID, "{}"));
		assertFalse(service.verifySignature(null, REQUEST_ID, DATA_ID, "{}"));
	}

	@Test
	public void returnsTrueWhenValidationDisabled()
	{
		service.setSignatureValidationEnabled(false);
		assertTrue(service.verifySignature("anything", REQUEST_ID, DATA_ID, "{}"));
	}
}
