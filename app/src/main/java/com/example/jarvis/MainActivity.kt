package com.example.jarvis

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.example.jarvis.databinding.ActivityMainBinding
import com.example.jarvis.ui.fragments.ConsoleFragment
import com.example.jarvis.ui.fragments.DashboardFragment
import com.example.jarvis.ui.fragments.RemindersFragment
import com.example.jarvis.ui.fragments.SettingsFragment
import com.example.jarvis.ui.fragments.TasksNotesFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val consoleFragment by lazy { ConsoleFragment() }
    private val dashboardFragment by lazy { DashboardFragment() }
    private val tasksNotesFragment by lazy { TasksNotesFragment() }
    private val remindersFragment by lazy { RemindersFragment() }
    private val settingsFragment by lazy { SettingsFragment() }

    private var activeFragment: Fragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        setupBottomNavigation(savedInstanceState)
    }

    private fun setupBottomNavigation(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) {
            // Initial fragment
            supportFragmentManager.beginTransaction()
                .add(R.id.fragment_container, consoleFragment, "console")
                .commit()
            activeFragment = consoleFragment
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_console -> switchFragment(consoleFragment, "console")
                R.id.nav_dashboard -> switchFragment(dashboardFragment, "dashboard")
                R.id.nav_tasks_notes -> switchFragment(tasksNotesFragment, "tasks_notes")
                R.id.nav_reminders -> switchFragment(remindersFragment, "reminders")
                R.id.nav_settings -> switchFragment(settingsFragment, "settings")
                else -> false
            }
        }
    }

    private fun switchFragment(targetFragment: Fragment, tag: String): Boolean {
        if (activeFragment == targetFragment) return true

        val transaction = supportFragmentManager.beginTransaction()

        // Hide current active fragment
        activeFragment?.let { transaction.hide(it) }

        // If fragment is already added, show it; otherwise add it
        val existing = supportFragmentManager.findFragmentByTag(tag)
        if (existing != null) {
            transaction.show(existing)
            activeFragment = existing
        } else {
            transaction.add(R.id.fragment_container, targetFragment, tag)
            activeFragment = targetFragment
        }

        transaction.commit()
        return true
    }
}