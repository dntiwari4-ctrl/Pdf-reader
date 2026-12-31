package com.docucraft.pdf.core

import com.docucraft.pdf.data.SignatureVerificationResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.SignerInformation
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import java.io.File
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfSignatureVerifier {

    private val dateFmt = SimpleDateFormat("MMM d, yyyy HH:mm z", Locale.US)

    fun verifySignatures(pdfFile: File, password: String? = null): Result<List<SignatureVerificationResult>> {
        return try {
            val fileBytes = pdfFile.readBytes()
            val fileLength = fileBytes.size.toLong()

            val doc = if (!password.isNullOrEmpty()) {
                PDDocument.load(pdfFile, password)
            } else {
                PDDocument.load(pdfFile)
            }

            doc.use {
                val sigFields = it.signatureFields
                val sigDicts = it.signatureDictionaries

                if (sigDicts.isEmpty()) {
                    return Result.success(emptyList())
                }

                val results = sigDicts.mapIndexed { idx, sig ->
                    val fieldName = sigFields.getOrNull(idx)?.fullyQualifiedName ?: "Signature${idx + 1}"
                    verifySingleSignature(fieldName, sig, fileBytes, fileLength)
                }
                Result.success(results)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun verifySingleSignature(
        fieldName: String,
        sig: PDSignature,
        pdfBytes: ByteArray,
        fileLength: Long
    ): SignatureVerificationResult {
        val signerNameFallback = sig.name ?: "Unknown Signer"
        val reason = sig.reason ?: ""
        val location = sig.location ?: ""
        val subFilter = sig.subFilter ?: "unknown"
        val signingTime = sig.signDate?.time?.let { dateFmt.format(it) } ?: "Not recorded"

        return try {
            val byteRange = sig.byteRange
            if (byteRange == null || byteRange.size != 4) {
                return invalidResult(
                    fieldName, signerNameFallback, reason, location, signingTime, subFilter,
                    "Missing or malformed /ByteRange in signature dictionary."
                )
            }
            val coversWhole = byteRange[0] == 0 &&
                (byteRange[2].toLong() + byteRange[3].toLong()) == fileLength

            val signedContent = sig.getSignedContent(pdfBytes)
            val cmsBytes = sig.getContents(pdfBytes)

            val cmsSignedData = if (subFilter.equals("adbe.pkcs7.sha1", ignoreCase = true)) {
                CMSSignedData(cmsBytes)
            } else {
                CMSSignedData(CMSProcessableByteArray(signedContent), cmsBytes)
            }

            val certStore = cmsSignedData.certificates
            val signers = cmsSignedData.signerInfos.signers
            if (signers.isEmpty()) {
                return invalidResult(
                    fieldName, signerNameFallback, reason, location, signingTime, subFilter,
                    "CMS signature container has no SignerInfo entries."
                )
            }

            val signerInfo: SignerInformation = signers.first()
            @Suppress("UNCHECKED_CAST")
            val allCerts = certStore.getMatches(null) as Collection<X509CertificateHolder>
            val certHolder = allCerts.firstOrNull { signerInfo.sid.match(it) }
                ?: return invalidResult(
                    fieldName, signerNameFallback, reason, location, signingTime, subFilter,
                    "Signer certificate not found inside CMS payload."
                )

            val x509: X509Certificate = JcaX509CertificateConverter().getCertificate(certHolder)
            val verifier = JcaSimpleSignerInfoVerifierBuilder().build(x509)
            val cryptoValid = runCatching { signerInfo.verify(verifier) }.getOrDefault(false)

            val now = Date()
            val certValidNow = !now.before(x509.notBefore) && !now.after(x509.notAfter)
            val selfSigned = x509.subjectX500Principal == x509.issuerX500Principal &&
                runCatching { x509.verify(x509.publicKey); true }.getOrDefault(false)

            val subjectDn = x509.subjectX500Principal.name
            val issuerDn = x509.issuerX500Principal.name
            val cn = PdfSignatureEngine.extractCn(subjectDn).ifBlank { signerNameFallback }
            val org = PdfSignatureEngine.extractOrg(subjectDn)
            val email = PdfSignatureEngine.extractEmail(subjectDn)
            val keyBits = when (val pk = x509.publicKey) {
                is RSAPublicKey -> pk.modulus.bitLength()
                is ECPublicKey -> pk.params.order.bitLength()
                else -> 0
            }
            val fingerprint = sha256Hex(x509.encoded)

            SignatureVerificationResult(
                fieldName = fieldName,
                signerName = cn,
                reason = reason,
                location = location,
                signingTime = signingTime,
                subFilter = subFilter,
                coversWholeDocument = coversWhole,
                signatureValid = cryptoValid,
                certificateValidNow = certValidNow,
                certificateSelfSigned = selfSigned,
                subjectDn = subjectDn,
                issuerDn = issuerDn,
                email = email,
                organization = org,
                serialNumber = x509.serialNumber.toString(16).uppercase(Locale.US),
                algorithm = x509.sigAlgName ?: "RSA/SHA-256",
                keySizeBits = keyBits,
                validFrom = dateFmt.format(x509.notBefore),
                validTo = dateFmt.format(x509.notAfter),
                sha256Fingerprint = fingerprint,
                errorMessage = if (cryptoValid) null else "Signature digest does not match document bytes."
            )
        } catch (e: Exception) {
            invalidResult(
                fieldName, signerNameFallback, reason, location, signingTime, subFilter,
                e.message ?: "Failed to parse digital signature."
            )
        }
    }

    private fun invalidResult(
        fieldName: String,
        signerName: String,
        reason: String,
        location: String,
        signingTime: String,
        subFilter: String,
        error: String
    ) = SignatureVerificationResult(
        fieldName = fieldName,
        signerName = signerName,
        reason = reason,
        location = location,
        signingTime = signingTime,
        subFilter = subFilter,
        coversWholeDocument = false,
        signatureValid = false,
        certificateValidNow = false,
        certificateSelfSigned = false,
        subjectDn = "",
        issuerDn = "",
        email = "",
        organization = "",
        serialNumber = "",
        algorithm = "",
        keySizeBits = 0,
        validFrom = "",
        validTo = "",
        sha256Fingerprint = "",
        errorMessage = error
    )

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
