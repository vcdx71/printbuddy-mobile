package tech.printbuddy.mobile.phone.data.net

import okhttp3.OkHttpClient
import okio.ByteString.Companion.decodeBase64
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** PEM-encoded private CA certificate(s) trusted alongside platform root anchors. */
data class CustomCa(
    val name: String,
    val pem: String,
) {
    override fun toString(): String = "CustomCa(name=$name)"
}

/** Base64-encoded PKCS#12 client identity used for mutual TLS. */
data class ClientCert(
    val name: String,
    val pkcs12Base64: String,
    val password: String,
) {
    override fun toString(): String = "ClientCert(name=$name)"
}

/**
 * Builds strict-TLS [OkHttpClient] instances matching `:wear`'s `RestTransport`.
 *
 * Optional [CustomCa] certificates are merged alongside the platform trust
 * anchors, and optional [ClientCert] identities supply mutual TLS. Certificate
 * chain validation and hostname verification are never weakened or bypassed.
 */
object TlsFactory {
    const val DEFAULT_CONNECT_TIMEOUT_S = 10L
    const val DEFAULT_READ_TIMEOUT_S = 15L
    const val DEFAULT_WRITE_TIMEOUT_S = 15L

    /**
     * Returns a configured [OkHttpClient.Builder]. Throws if [customCa] or
     * [clientCert] cannot be parsed or unlocked so callers can surface the error
     * or fall back explicitly to strict default platform TLS.
     */
    fun newClientBuilder(
        customCa: CustomCa? = null,
        clientCert: ClientCert? = null,
        connectTimeoutSeconds: Long = DEFAULT_CONNECT_TIMEOUT_S,
        readTimeoutSeconds: Long = DEFAULT_READ_TIMEOUT_S,
        writeTimeoutSeconds: Long = DEFAULT_WRITE_TIMEOUT_S,
    ): OkHttpClient.Builder {
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
        return applyTls(builder, customCa, clientCert)
    }

    fun buildClient(
        customCa: CustomCa? = null,
        clientCert: ClientCert? = null,
        connectTimeoutSeconds: Long = DEFAULT_CONNECT_TIMEOUT_S,
        readTimeoutSeconds: Long = DEFAULT_READ_TIMEOUT_S,
        writeTimeoutSeconds: Long = DEFAULT_WRITE_TIMEOUT_S,
    ): OkHttpClient = newClientBuilder(
        customCa = customCa,
        clientCert = clientCert,
        connectTimeoutSeconds = connectTimeoutSeconds,
        readTimeoutSeconds = readTimeoutSeconds,
        writeTimeoutSeconds = writeTimeoutSeconds,
    ).build()

    fun applyTls(
        builder: OkHttpClient.Builder,
        customCa: CustomCa?,
        clientCert: ClientCert?,
    ): OkHttpClient.Builder {
        if (customCa == null && clientCert == null) return builder
        val trustManager = buildTrustManager(customCa)
        val keyManagers = clientCert?.let(::buildKeyManagers)
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(keyManagers, arrayOf(trustManager), SecureRandom())
        return builder.sslSocketFactory(ssl.socketFactory, trustManager)
    }

    fun buildTrustManager(customCa: CustomCa?): X509TrustManager {
        val defaultTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
        val defaultTm = defaultTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        if (customCa == null) return defaultTm

        val trimmedPem = customCa.pem.trim()
        require(trimmedPem.isNotEmpty()) { "Custom CA PEM contains no X.509 certificates" }

        val cf = CertificateFactory.getInstance("X.509")
        val customCerts = cf.generateCertificates(
            ByteArrayInputStream(trimmedPem.toByteArray(Charsets.UTF_8)),
        )
        require(customCerts.isNotEmpty()) { "Custom CA PEM contains no X.509 certificates" }

        val merged = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        defaultTm.acceptedIssuers.forEachIndexed { i, cert ->
            merged.setCertificateEntry("sys_$i", cert)
        }
        customCerts.forEachIndexed { i, cert ->
            merged.setCertificateEntry("custom_$i", cert)
        }
        val mergedTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(merged) }
        return mergedTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    fun buildKeyManagers(cert: ClientCert): Array<KeyManager> {
        val bytes = cert.pkcs12Base64.trim().decodeBase64()?.toByteArray()
            ?: throw IllegalArgumentException("Client certificate is not valid Base64")
        require(bytes.isNotEmpty()) { "Client certificate data is empty" }
        val passwordChars = cert.password.toCharArray()
        return try {
            val ks = KeyStore.getInstance("PKCS12")
            ks.load(ByteArrayInputStream(bytes), passwordChars)
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(ks, passwordChars)
            }.keyManagers
        } finally {
            passwordChars.fill('\u0000')
        }
    }
}
