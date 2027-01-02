package com.jawad.honorcam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)

            findPreference<androidx.preference.Preference>("pref_diagnostics")?.setOnPreferenceClickListener {
                val text = Diagnostics.dump(requireContext())
                val tv = TextView(requireContext()).apply {
                    this.text = text
                    textSize = 11f
                    setPadding(32, 24, 32, 24)
                    setTextIsSelectable(true)
                }
                AlertDialog.Builder(requireContext())
                    .setTitle("Camera diagnostics")
                    .setView(ScrollView(requireContext()).apply { addView(tv) })
                    .setPositiveButton("Copy") { _, _ ->
                        val cb = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("diagnostics", text))
                    }
                    .setNegativeButton("Close", null)
                    .show()
                true
            }

            findPreference<androidx.preference.Preference>("pref_reset")?.setOnPreferenceClickListener {
                AlertDialog.Builder(requireContext())
                    .setTitle("Restore defaults?")
                    .setMessage("All settings, the saved mode and the saved filter go back to the defaults.")
                    .setPositiveButton("Restore") { _, _ ->
                        preferenceManager.sharedPreferences?.edit()?.clear()?.apply()
                        requireActivity().recreate()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
        }
    }
}
