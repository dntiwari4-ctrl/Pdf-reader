package com.docucraft.pdf.core

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File

object PdfSecurityEngine {

    data class ProtectOptions(
        val userPassword: String,
        val ownerPassword: String = userPassword,
        val allowPrinting: Boolean = true,
        val allowCopy: Boolean = false,
        val allowModify: Boolean = false,
        val allowAnnotate: Boolean = true
    )

    fun isEncrypted(file: File): Boolean {
        return try {
            PDDocument.load(file).use { doc -> doc.isEncrypted }
        } catch (_: InvalidPasswordException) {
            true
        } catch (_: Exception) {
            false
        }
    }

    fun unlockPdf(inputFile: File, password: String, outputFile: File): Result<Int> {
        return try {
            PDDocument.load(inputFile, password).use { doc ->
                val pageCount = doc.numberOfPages
                if (doc.isEncrypted) {
                    doc.setAllSecurityToBeRemoved(true)
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                Result.success(pageCount)
            }
        } catch (_: InvalidPasswordException) {
            Result.failure(IllegalArgumentException("Incorrect password. Please double-check and try again."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun protectPdf(
        inputFile: File,
        currentPassword: String? = null,
        options: ProtectOptions,
        outputFile: File
    ): Result<Int> {
        return try {
            require(options.userPassword.isNotBlank() || options.ownerPassword.isNotBlank()) {
                "Please enter at least one password."
            }
            val doc = if (!currentPassword.isNullOrEmpty()) {
                PDDocument.load(inputFile, currentPassword)
            } else {
                PDDocument.load(inputFile)
            }
            doc.use {
                val ap = AccessPermission().apply {
                    setCanPrint(options.allowPrinting)
                    setCanExtractContent(options.allowCopy)
                    setCanModify(options.allowModify)
                    setCanModifyAnnotations(options.allowAnnotate)
                    setCanFillInForm(options.allowAnnotate)
                    setCanAssembleDocument(options.allowModify)
                }
                val ownerPass = options.ownerPassword.ifBlank { options.userPassword }
                val spp = StandardProtectionPolicy(ownerPass, options.userPassword, ap).apply {
                    encryptionKeyLength = 128
                    permissions = ap
                    isPreferAES = true
                }
                it.protect(spp)
                outputFile.parentFile?.mkdirs()
                it.save(outputFile)
                Result.success(it.numberOfPages)
            }
        } catch (_: InvalidPasswordException) {
            Result.failure(IllegalArgumentException("Current PDF password is incorrect."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
