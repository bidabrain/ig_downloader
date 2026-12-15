package com.mediasave

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.File
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView

class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)

        findViewById<MaterialToolbar>(R.id.aboutToolbar)
            .setNavigationOnClickListener { finish() }

        // ── About info ───────────────────────────────────────────────────────────
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) {
            null
        } ?: "?"
        findViewById<TextView>(R.id.aboutVersion).text =
            getString(R.string.about_version_label) + " " + versionName

        findViewById<MaterialCardView>(R.id.aboutRepoCard).setOnClickListener {
            openUrl(getString(R.string.about_repo_url))
        }

        // ── Update check (GitHub builds only) ────────────────────────────────────
        if (BuildConfig.SELF_UPDATE) {
            val card = findViewById<MaterialCardView>(R.id.aboutUpdateCard)
            card.visibility = View.VISIBLE
            card.setOnClickListener { checkForUpdate(versionName) }
        }
    }

    private var updateBusy = false
    private var pendingApk: File? = null

    override fun onResume() {
        super.onResume()
        // Back from the "install unknown apps" settings screen with a finished download.
        val apk = pendingApk
        if (apk != null && apk.exists() && Updater.canInstall(this)) {
            pendingApk = null
            Updater.install(this, apk)
        }
    }

    private fun setUpdateStatus(text: String) {
        findViewById<TextView>(R.id.aboutUpdateStatus).text = text
    }

    private fun checkForUpdate(current: String) {
        if (updateBusy) return
        updateBusy = true
        setUpdateStatus(getString(R.string.update_checking))
        Thread {
            val result = runCatching { Updater.fetchLatest() }
            runOnUiThread {
                updateBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val release = result.getOrElse {
                    setUpdateStatus(getString(R.string.update_failed, it.message ?: it.javaClass.simpleName))
                    return@runOnUiThread
                }
                if (!Updater.isNewer(release.version, current)) {
                    setUpdateStatus(getString(R.string.update_latest, current))
                    return@runOnUiThread
                }
                setUpdateStatus(getString(R.string.update_available_title, release.version))
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.update_available_title, release.version))
                    .setMessage(getString(R.string.update_available_msg, current, release.notes))
                    .setPositiveButton(R.string.update_download) { _, _ -> downloadAndInstall(release) }
                    .setNegativeButton(R.string.update_later, null)
                    .show()
            }
        }.start()
    }

    private fun downloadAndInstall(release: Updater.Release) {
        if (updateBusy) return
        updateBusy = true
        setUpdateStatus(getString(R.string.update_downloading, 0))
        Thread {
            val result = runCatching {
                Updater.download(this, release.apkUrl) { pct ->
                    if (pct >= 0) runOnUiThread { setUpdateStatus(getString(R.string.update_downloading, pct)) }
                }
            }
            runOnUiThread {
                updateBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val apk = result.getOrElse {
                    setUpdateStatus(getString(R.string.update_failed, it.message ?: it.javaClass.simpleName))
                    return@runOnUiThread
                }
                setUpdateStatus(getString(R.string.update_available_title, release.version))
                if (Updater.canInstall(this)) {
                    Updater.install(this, apk)
                } else {
                    pendingApk = apk
                    Toast.makeText(this, R.string.update_allow_install, Toast.LENGTH_LONG).show()
                    Updater.openInstallPermissionSettings(this)
                }
            }
        }.start()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }
}
