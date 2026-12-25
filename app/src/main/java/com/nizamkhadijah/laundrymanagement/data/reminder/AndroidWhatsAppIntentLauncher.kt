package com.nizamkhadijah.laundrymanagement.data.reminder

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.nizamkhadijah.laundrymanagement.domain.model.WhatsAppPhoneFormatter
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppIntentLauncher
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppLaunchResult

/**
 * Manual WhatsApp Android Intent launcher (no WhatsApp Business API or auto-sending).
 * Falls back cleanly with descriptive errors and clipboard copy when phone is invalid
 * or WhatsApp is not installed.
 */
class AndroidWhatsAppIntentLauncher(
    private val context: Context
) : WhatsAppIntentLauncher {

    override fun openWhatsApp(rawPhone: String?, message: String): WhatsAppLaunchResult {
        val phoneResult = WhatsAppPhoneFormatter.normalizeAndValidate(rawPhone)
        val validPhone = when (phoneResult) {
            is WhatsAppPhoneFormatter.ValidationResult.Valid -> phoneResult
            is WhatsAppPhoneFormatter.ValidationResult.Invalid -> {
                return WhatsAppLaunchResult.InvalidPhone(phoneResult.reason)
            }
        }

        val installedPackage = findInstalledWhatsAppPackage()
            ?: return WhatsAppLaunchResult.WhatsAppNotInstalled(
                "Aplikasi WhatsApp tidak ditemukan di perangkat ini. Anda dapat menyalin pesan untuk dikirim manual."
            )

        val encodedText = Uri.encode(message)
        val uri = Uri.parse("https://wa.me/${validPhone.e164Digits}?text=$encodedText")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(installedPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            WhatsAppLaunchResult.Opened(
                normalizedPhone = validPhone.display,
                packageName = installedPackage
            )
        } catch (_: ActivityNotFoundException) {
            WhatsAppLaunchResult.WhatsAppNotInstalled(
                "WhatsApp tidak dapat membuka tautan pesan. Silakan salin pesan untuk dikirim manual."
            )
        } catch (e: Exception) {
            WhatsAppLaunchResult.LaunchFailed(
                e.message ?: "Gagal membuka aplikasi WhatsApp."
            )
        }
    }

    override fun copyMessageToClipboard(message: String): Boolean {
        return try {
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
            val clip = ClipData.newPlainText("Pesan WhatsApp Zamira Wash", message)
            clipboard.setPrimaryClip(clip)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findInstalledWhatsAppPackage(): String? {
        val pm = context.packageManager
        for (pkg in WHATSAPP_PACKAGES) {
            val installed = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            if (installed) return pkg
        }
        return null
    }

    companion object {
        private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
    }
}
