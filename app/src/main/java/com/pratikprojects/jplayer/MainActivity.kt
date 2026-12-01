package com.pratikprojects.jplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.pratikprojects.jplayer.databinding.ActivityMainBinding
import com.pratikprojects.jplayer.fragments.BrowseFragment
import com.pratikprojects.jplayer.fragments.HomeFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private var homeFragment = HomeFragment()
    private var browseFragment = BrowseFragment()
    private var activeFragment: Fragment = homeFragment

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Environment.isExternalStorageManager()) {
            homeFragment.refreshHistory()
            browseFragment.navigateToDirectory(Environment.getExternalStorageDirectory())
        }
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            homeFragment.refreshHistory()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()
        setupFragments()
        setupBottomNavigation()
        ensureStoragePermissions()
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }
    }

    private fun setupFragments() {
        val existingHome = supportFragmentManager.findFragmentByTag(TAG_HOME) as? HomeFragment
        val existingBrowse = supportFragmentManager.findFragmentByTag(TAG_BROWSE) as? BrowseFragment

        if (existingHome != null && existingBrowse != null) {
            homeFragment = existingHome
            browseFragment = existingBrowse
            activeFragment = if (binding.bottomNavigation.selectedItemId == R.id.nav_browse) {
                browseFragment
            } else {
                homeFragment
            }

            supportFragmentManager.beginTransaction()
                .apply {
                    if (activeFragment === browseFragment) {
                        hide(homeFragment)
                        show(browseFragment)
                    } else {
                        hide(browseFragment)
                        show(homeFragment)
                    }
                }
                .commitNowAllowingStateLoss()
        } else {
            homeFragment = HomeFragment()
            browseFragment = BrowseFragment()
            activeFragment = homeFragment

            supportFragmentManager.beginTransaction()
                .add(R.id.fragmentContainer, browseFragment, TAG_BROWSE)
                .hide(browseFragment)
                .add(R.id.fragmentContainer, homeFragment, TAG_HOME)
                .commitNowAllowingStateLoss()
        }
    }


    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    switchFragment(homeFragment)
                    binding.toolbar.title = "JPlayer"
                    true
                }
                R.id.nav_browse -> {
                    switchFragment(browseFragment)
                    binding.toolbar.title = "Browse"
                    true
                }
                else -> false
            }
        }
    }

    private fun switchFragment(target: Fragment) {
        if (target === activeFragment) return
        supportFragmentManager.beginTransaction()
            .hide(activeFragment)
            .show(target)
            .commit()
        activeFragment = target
    }

    private fun ensureStoragePermissions() {
        if (!Environment.isExternalStorageManager()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Storage Access Required")
                .setMessage("Grant All Files Access so JPlayer can browse all internal storage folders and detect new videos in real time.")
                .setPositiveButton("Grant Access") { _, _ ->
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = "package:$packageName".toUri()
                    }
                    allFilesAccessLauncher.launch(intent)
                }
                .setNegativeButton("Media Only") { _, _ ->
                    val permission = Manifest.permission.READ_MEDIA_VIDEO
                    if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                        mediaPermissionLauncher.launch(permission)
                    }
                }
                .show()
        }
    }

    companion object {
        private const val TAG_HOME = "tag_home"
        private const val TAG_BROWSE = "tag_browse"
    }
}
