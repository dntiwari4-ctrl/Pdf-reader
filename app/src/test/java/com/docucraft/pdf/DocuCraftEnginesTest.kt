package com.docucraft.pdf

import com.docucraft.pdf.core.PdfSecurityEngine
import com.docucraft.pdf.core.PdfSignatureEngine
import com.docucraft.pdf.core.PdfSignatureVerifier
import com.docucraft.pdf.core.PdfToWordEngine
import com.docucraft.pdf.core.PdfToolsEngine
import com.docucraft.pdf.core.WordToPdfEngine
import com.docucraft.pdf.data.SignatureStatus
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.Security
import java.util.zip.ZipFile

class DocuCraftEnginesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    companion object {
        @JvmStatic
        @BeforeClass
        fun initProvider() {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        }
    }

    @Test
    fun samplePdfCreateExtractAndSearch() {
        val sample = File(tempFolder.root, "sample.pdf")
        val createRes = PdfToolsEngine.createSamplePdf(sample)
        assertTrue("Expected sample PDF creation success", createRes.isSuccess)
        assertTrue(sample.exists() && sample.length() > 500)

        val text = PdfToolsEngine.extractText(sample).getOrThrow()
        assertTrue(text.contains("DocuCraft PDF"))
        assertTrue(text.contains("Signature", ignoreCase = true))

        val hits = PdfToolsEngine.searchInPdf(sample, "signature").getOrThrow()
        assertTrue(hits.isNotEmpty())
        assertEquals(0, hits.first().pageIndex)
    }

    @Test
    fun protectAndUnlockRoundTrip() {
        val src = File(tempFolder.root, "plain.pdf")
        PdfToolsEngine.createSamplePdf(src).getOrThrow()
        assertFalse(PdfSecurityEngine.isEncrypted(src))

        val locked = File(tempFolder.root, "locked.pdf")
        PdfSecurityEngine.protectPdf(
            inputFile = src,
            options = PdfSecurityEngine.ProtectOptions(
                userPassword = "secret123",
                ownerPassword = "owner456",
                allowPrinting = true,
                allowCopy = false
            ),
            outputFile = locked
        ).getOrThrow()
        assertTrue(PdfSecurityEngine.isEncrypted(locked))

        val wrongUnlock = File(tempFolder.root, "wrong.pdf")
        assertTrue(PdfSecurityEngine.unlockPdf(locked, "badpass", wrongUnlock).isFailure)

        val unlocked = File(tempFolder.root, "unlocked.pdf")
        val pages = PdfSecurityEngine.unlockPdf(locked, "secret123", unlocked).getOrThrow()
        assertEquals(2, pages)
        assertFalse(PdfSecurityEngine.isEncrypted(unlocked))
    }

    @Test
    fun mergeSplitOrganizeWatermarkAndPageNumbers() {
        val pdf1 = File(tempFolder.root, "p1.pdf")
        val pdf2 = File(tempFolder.root, "p2.pdf")
        PdfToolsEngine.createSamplePdf(pdf1).getOrThrow()
        PdfToolsEngine.createSamplePdf(pdf2).getOrThrow()

        val merged = File(tempFolder.root, "merged.pdf")
        assertEquals(4, PdfToolsEngine.mergePdfs(listOf(pdf1, pdf2), merged).getOrThrow())

        val extracted = File(tempFolder.root, "ext.pdf")
        val range = PdfToolsEngine.parsePageRange("1, 3-4", 4)
        assertEquals(listOf(0, 2, 3), range)
        assertEquals(3, PdfToolsEngine.extractPagesToPdf(merged, range, extracted).getOrThrow())

        val splitZip = File(tempFolder.root, "split.zip")
        assertEquals(2, PdfToolsEngine.splitEveryNPagesToZip(merged, 2, splitZip).getOrThrow())
        assertTrue(splitZip.exists() && splitZip.length() > 100)

        val organized = File(tempFolder.root, "org.pdf")
        val orgCount = PdfToolsEngine.organizePages(
            merged,
            listOf(
                PdfToolsEngine.PagePlanItem(1, 90),
                PdfToolsEngine.PagePlanItem(0, 0)
            ),
            organized
        ).getOrThrow()
        assertEquals(2, orgCount)

        val watermarked = File(tempFolder.root, "wm.pdf")
        assertEquals(2, PdfToolsEngine.addWatermark(organized, watermarked, "DRAFT").getOrThrow())

        val numbered = File(tempFolder.root, "num.pdf")
        assertEquals(2, PdfToolsEngine.addPageNumbers(watermarked, numbered).getOrThrow())
        assertTrue(PdfToolsEngine.extractText(numbered).getOrThrow().contains("Page 1 of 2"))
    }

    @Test
    fun metadataReadAndUpdate() {
        val src = File(tempFolder.root, "meta_src.pdf")
        PdfToolsEngine.createSamplePdf(src).getOrThrow()

        val out = File(tempFolder.root, "meta_out.pdf")
        PdfToolsEngine.updateMetadata(src, out, "Custom Title", "Alice", "Testing", "kotlin,pdf").getOrThrow()

        val meta = PdfToolsEngine.readMetadata(out).getOrThrow()
        assertEquals("Custom Title", meta.title)
        assertEquals("Alice", meta.author)
        assertEquals("Testing", meta.subject)
        assertEquals("kotlin,pdf", meta.keywords)
    }

    @Test
    fun pdfToWordAndWordToPdfRoundTrip() {
        val srcPdf = File(tempFolder.root, "source.pdf")
        PdfToolsEngine.createSamplePdf(srcPdf).getOrThrow()

        val outDocx = File(tempFolder.root, "exported.docx")
        val convRes = PdfToWordEngine.convertPdfToDocx(
            pdfFile = srcPdf,
            outputDocx = outDocx,
            options = PdfToWordEngine.ConvertOptions(includePageImages = false, preservePageBreaks = true)
        ).getOrThrow()
        assertEquals(2, convRes.pageCount)
        assertTrue(convRes.wordCount > 20)

        ZipFile(outDocx).use { zf ->
            assertTrue(zf.getEntry("[Content_Types].xml") != null)
            assertTrue(zf.getEntry("word/document.xml") != null)
            val xml = zf.getInputStream(zf.getEntry("word/document.xml")).bufferedReader().readText()
            assertTrue(xml.contains("DocuCraft"))
        }

        val backToPdf = File(tempFolder.root, "back.pdf")
        val backPages = WordToPdfEngine.convertToPdf(outDocx, backToPdf).getOrThrow()
        assertTrue(backPages >= 2)
        val extracted = PdfToolsEngine.extractText(backToPdf).getOrThrow()
        assertTrue(extracted.contains("DocuCraft"))
    }

    @Test
    fun digitalSignatureSignVerifyAndTamperDetection() {
        val certInfo = PdfSignatureEngine.createSelfSignedCertificate(
            outputDir = File(tempFolder.root, "certs"),
            fullName = "Jane Doe",
            email = "jane@example.com",
            organization = "DocuCraft Labs",
            password = "certpass",
            validityYears = 2
        ).getOrThrow()

        val certFile = File(certInfo.filePath)
        assertTrue(certFile.exists())

        val srcPdf = File(tempFolder.root, "unsigned.pdf")
        PdfToolsEngine.createSamplePdf(srcPdf).getOrThrow()

        val signedPdf = File(tempFolder.root, "signed.pdf")
        PdfSignatureEngine.signPdf(
            PdfSignatureEngine.SignRequest(
                inputPdf = srcPdf,
                outputPdf = signedPdf,
                p12File = certFile,
                p12Password = "certpass",
                signerName = "Jane Doe",
                reason = "Unit Test Approval",
                location = "Local JVM",
                pageIndex = 0,
                includeVisualAppearance = false // headless JVM test has no Android Canvas
            )
        ).getOrThrow()

        val verified = PdfSignatureVerifier.verifySignatures(signedPdf).getOrThrow()
        assertEquals(1, verified.size)
        val first = verified.first()
        assertTrue("Signature must be cryptographically valid", first.signatureValid)
        assertTrue("Signature must cover whole document", first.coversWholeDocument)
        assertTrue("Certificate must be valid now", first.certificateValidNow)
        assertEquals(SignatureStatus.VALID_SELF_SIGNED, first.overallStatus)
        assertEquals("Jane Doe", first.signerName)
        assertEquals("DocuCraft Labs", first.organization)
        assertEquals(2048, first.keySizeBits)
        assertTrue(first.sha256Fingerprint.isNotBlank())

        // Append trailing bytes to simulate post-signing modification
        val tamperedPdf = File(tempFolder.root, "tampered.pdf")
        tamperedPdf.writeBytes(signedPdf.readBytes() + "\n% tampered".toByteArray())
        val tamperedRes = PdfSignatureVerifier.verifySignatures(tamperedPdf).getOrThrow().first()
        assertFalse("Tampered PDF must not cover whole document", tamperedRes.coversWholeDocument)
        assertEquals(SignatureStatus.MODIFIED_AFTER_SIGNING, tamperedRes.overallStatus)
    }

    @Test
    fun plainTextToPdfConversion() {
        val mdFile = File(tempFolder.root, "notes.md")
        mdFile.writeText("# Meeting Notes\n\n## Action Items\n- Ship DocuCraft PDF\n- Test digital signatures\n")
        val outPdf = File(tempFolder.root, "notes.pdf")
        val pages = WordToPdfEngine.convertToPdf(mdFile, outPdf).getOrThrow()
        assertEquals(1, pages)
        val text = PdfToolsEngine.extractText(outPdf).getOrThrow()
        assertTrue(text.contains("Meeting Notes"))
        assertTrue(text.contains("Ship DocuCraft PDF"))
    }
}
