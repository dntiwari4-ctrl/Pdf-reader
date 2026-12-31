package com.docucraft.pdf.core

import android.graphics.Bitmap
import com.docucraft.pdf.data.SavedCertInfo
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.visible.PDVisibleSigProperties
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.visible.PDVisibleSignDesigner
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

object PdfSignatureEngine {

    data class SignRequest(
        val inputPdf: File,
        val outputPdf: File,
        val p12File: File,
        val p12Password: String,
        val signerName: String,
        val reason: String,
        val location: String,
        val pageIndex: Int = 0, // 0-based
        val rectLeftFraction: Float = 0.52f, // 0..1 of page width
        val rectTopFraction: Float = 0.78f,  // 0..1 from top of page
        val rectWidthFraction: Float = 0.40f,
        val rectHeightFraction: Float = 0.13f,
        val includeVisualAppearance: Boolean = true,
        val handwrittenSignature: Bitmap? = null,
        val showStampDetails: Boolean = true
    )

    fun createSelfSignedCertificate(
        outputDir: File,
        fullName: String,
        email: String,
        organization: String,
        password: String,
        validityYears: Int = 3
    ): Result<SavedCertInfo> {
        return try {
            require(fullName.isNotBlank()) { "Signer full name is required." }
            require(password.length >= 4) { "Keystore password must be at least 4 characters." }

            outputDir.mkdirs()
            val keyPairGen = KeyPairGenerator.getInstance("RSA")
            keyPairGen.initialize(2048, SecureRandom())
            val keyPair = keyPairGen.generateKeyPair()

            val now = System.currentTimeMillis()
            val notBefore = Date(now - 60_000L)
            val cal = Calendar.getInstance().apply {
                time = Date(now)
                add(Calendar.YEAR, validityYears.coerceIn(1, 10))
            }
            val notAfter = cal.time

            val dnParts = buildList {
                add("CN=${escapeDn(fullName.trim())}")
                if (organization.isNotBlank()) add("O=${escapeDn(organization.trim())}")
                if (email.isNotBlank()) add("E=${escapeDn(email.trim())}")
            }
            val x500Name = X500Name(dnParts.joinToString(", "))
            val serial = BigInteger(128, SecureRandom()).abs().add(BigInteger.ONE)

            val certBuilder = JcaX509v3CertificateBuilder(
                x500Name,
                serial,
                notBefore,
                notAfter,
                x500Name,
                keyPair.public
            )
            certBuilder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
            certBuilder.addExtension(
                Extension.keyUsage,
                true,
                KeyUsage(KeyUsage.digitalSignature or KeyUsage.nonRepudiation)
            )

            val contentSigner = JcaContentSignerBuilder("SHA256withRSA")
                .build(keyPair.private)
            val certHolder = certBuilder.build(contentSigner)
            val cert = JcaX509CertificateConverter()
                .getCertificate(certHolder)

            val alias = "docucraft_${UUID.randomUUID().toString().take(8)}"
            val certFile = File(outputDir, "$alias.p12")

            val keyStore = KeyStore.getInstance("PKCS12")
            keyStore.load(null, null)
            val chars = password.toCharArray()
            keyStore.setKeyEntry(alias, keyPair.private, chars, arrayOf<Certificate>(cert))
            FileOutputStream(certFile).use { fos ->
                keyStore.store(fos, chars)
            }

            Result.success(
                SavedCertInfo(
                    id = alias,
                    alias = alias,
                    displayName = fullName.trim(),
                    email = email.trim(),
                    organization = organization.trim(),
                    filePath = certFile.absolutePath,
                    createdAtMs = now,
                    expiresAtMs = notAfter.time
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun inspectPkcs12(p12File: File, password: String): Result<Triple<String, String, Long>> {
        return try {
            val (key, chain) = loadKeyAndChain(p12File, password)
            val leaf = chain.first()
            val cn = extractCn(leaf.subjectX500Principal.name)
            val org = extractOrg(leaf.subjectX500Principal.name)
            if (key == null) error("No private key found in certificate file.")
            Result.success(Triple(cn, org, leaf.notAfter.time))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signPdf(request: SignRequest): Result<File> {
        return try {
            val (privateKey, certChain) = loadKeyAndChain(request.p12File, request.p12Password)
            val signerCert = certChain.first()
            val effectiveName = request.signerName.ifBlank {
                extractCn(signerCert.subjectX500Principal.name).ifBlank { "DocuCraft Signer" }
            }

            request.outputPdf.parentFile?.mkdirs()

            PDDocument.load(request.inputPdf).use { doc ->
                val pageIdx = request.pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                val page = doc.getPage(pageIdx)
                val box = page.cropBox ?: page.mediaBox

                val signature = PDSignature().apply {
                    setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                    setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                    name = effectiveName
                    location = request.location.ifBlank { "Signed with DocuCraft PDF" }
                    reason = request.reason.ifBlank { "Document Approval" }
                    signDate = Calendar.getInstance()
                }

                val sigOptions = SignatureOptions().apply {
                    preferredSignatureSize = 32768 // Enough room for full cert chain + CMS
                    this.page = pageIdx
                }

                var tempStampFile: File? = null
                try {
                    if (request.includeVisualAppearance) {
                        val stampBitmap = renderSignatureStampBitmap(
                            signerName = effectiveName,
                            reason = signature.reason,
                            location = signature.location,
                            handwritten = request.handwrittenSignature,
                            showDetails = request.showStampDetails
                        )
                        val x = (request.rectLeftFraction.coerceIn(0f, 0.9f)) * box.width
                        val yFromTop = (request.rectTopFraction.coerceIn(0f, 0.9f)) * box.height
                        val width = (request.rectWidthFraction.coerceIn(0.15f, 0.9f)) * box.width
                        val height = (request.rectHeightFraction.coerceIn(0.06f, 0.4f)) * box.height

                        val pngOut = ByteArrayOutputStream()
                        stampBitmap.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
                        val pngBytes = pngOut.toByteArray()

                        val designer = PDVisibleSignDesigner(
                            request.inputPdf.absolutePath,
                            ByteArrayInputStream(pngBytes),
                            pageIdx + 1
                        ).apply {
                            xAxis(x)
                            yAxis(yFromTop)
                            width(width)
                            height(height)
                            zoom(0f)
                        }
                        val props = PDVisibleSigProperties().apply {
                            signerName(effectiveName)
                            signerLocation(signature.location)
                            signatureReason(signature.reason)
                            preferredSize(0)
                            page(pageIdx + 1)
                            visualSignEnabled(true)
                            setPdVisibleSignature(designer)
                            buildSignature()
                        }
                        sigOptions.setVisualSignature(props.visibleSignature)
                        stampBitmap.recycle()
                    }

                    val sigInterface = SignatureInterface { content: InputStream ->
                        signContentCms(content.readBytes(), privateKey, certChain)
                    }

                    doc.addSignature(signature, sigInterface, sigOptions)

                    FileOutputStream(request.outputPdf).use { fos ->
                        doc.saveIncremental(fos)
                    }
                } finally {
                    sigOptions.close()
                    tempStampFile?.delete()
                }
            }

            Result.success(request.outputPdf)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun signContentCms(
        content: ByteArray,
        privateKey: PrivateKey,
        certChain: List<X509Certificate>
    ): ByteArray {
        val certStore = JcaCertStore(certChain)
        val gen = CMSSignedDataGenerator()
        val contentSigner = JcaContentSignerBuilder("SHA256withRSA")
            .build(privateKey)
        val digestProvider = JcaDigestCalculatorProviderBuilder().build()
        gen.addSignerInfoGenerator(
            JcaSignerInfoGeneratorBuilder(digestProvider)
                .build(contentSigner, certChain.first())
        )
        gen.addCertificates(certStore)
        val msg = CMSProcessableByteArray(content)
        val signedData = gen.generate(msg, false)
        return signedData.encoded
    }

    private fun loadKeyAndChain(p12File: File, password: String): Pair<PrivateKey, List<X509Certificate>> {
        val chars = password.toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(p12File).use { fis ->
            ks.load(fis, chars)
        }
        val aliases = ks.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (ks.isKeyEntry(alias)) {
                val key = ks.getKey(alias, chars) as? PrivateKey ?: continue
                val chain = ks.getCertificateChain(alias)
                    ?.mapNotNull { it as? X509Certificate }
                    .orEmpty()
                if (chain.isNotEmpty()) {
                    return key to chain
                }
            }
        }
        error("No valid signing key & certificate found in keystore.")
    }

    private fun renderSignatureStampBitmap(
        signerName: String,
        reason: String,
        location: String,
        handwritten: Bitmap?,
        showDetails: Boolean
    ): Bitmap {
        val width = 900
        val height = 280
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.argb(242, 255, 255, 255))

        val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(59, 91, 219)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawRoundRect(6f, 6f, width - 6f, height - 6f, 20f, 20f, borderPaint)

        // Left accent bar
        val accentPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(59, 91, 219)
        }
        canvas.drawRoundRect(16f, 20f, 28f, height - 20f, 6f, 6f, accentPaint)

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US).format(Date())
        val sigAreaRight = if (showDetails) 430f else width - 24f

        if (handwritten != null) {
            val availW = sigAreaRight - 44f
            val availH = height - 48f
            val scale = minOf(availW / handwritten.width.coerceAtLeast(1), availH / handwritten.height.coerceAtLeast(1))
            val drawW = handwritten.width * scale
            val drawH = handwritten.height * scale
            val left = 44f + (availW - drawW) / 2f
            val top = 24f + (availH - drawH) / 2f
            val dst = android.graphics.RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(handwritten, null, dst, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
        } else {
            val scriptPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(20, 34, 82)
                textSize = 54f
                typeface = android.graphics.Typeface.create(
                    android.graphics.Typeface.SERIF,
                    android.graphics.Typeface.ITALIC or android.graphics.Typeface.BOLD
                )
            }
            val truncated = if (signerName.length > 22) signerName.take(20) + "…" else signerName
            canvas.drawText(truncated, 46f, height / 2f + 16f, scriptPaint)
        }

        if (showDetails) {
            val dividerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(210, 218, 235)
                strokeWidth = 3f
            }
            canvas.drawLine(444f, 28f, 444f, height - 28f, dividerPaint)

            val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(22, 128, 61)
                textSize = 26f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(30, 41, 59)
                textSize = 24f
            }
            val subPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(71, 85, 105)
                textSize = 21f
            }

            canvas.drawText("✓ DIGITALLY SIGNED", 464f, 58f, titlePaint)
            canvas.drawText("By: ${signerName.take(28)}", 464f, 102f, bodyPaint)
            canvas.drawText("Date: $dateStr", 464f, 142f, subPaint)
            if (reason.isNotBlank()) {
                canvas.drawText("Reason: ${reason.take(28)}", 464f, 180f, subPaint)
            }
            if (location.isNotBlank()) {
                canvas.drawText("Location: ${location.take(26)}", 464f, 218f, subPaint)
            }
        }
        return bitmap
    }

    private fun escapeDn(value: String): String {
        return value.replace(",", "\\,").replace("=", "\\=").replace("+", "\\+")
    }

    internal fun extractCn(dn: String): String {
        val regex = Regex("(?:^|,\\s*)CN=([^,]+)")
        return regex.find(dn)?.groupValues?.get(1)?.replace("\\,", ",") ?: dn
    }

    internal fun extractOrg(dn: String): String {
        val regex = Regex("(?:^|,\\s*)O=([^,]+)")
        return regex.find(dn)?.groupValues?.get(1)?.replace("\\,", ",") ?: ""
    }

    internal fun extractEmail(dn: String): String {
        val regex = Regex("(?:^|,\\s*)(?:E|EMAILADDRESS)=([^,]+)", RegexOption.IGNORE_CASE)
        return regex.find(dn)?.groupValues?.get(1)?.replace("\\,", ",") ?: ""
    }
}
