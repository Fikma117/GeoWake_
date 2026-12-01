package com.example.geowake_.ui.alarm

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.geowake_.App
import com.example.geowake_.R
import com.example.geowake_.databinding.FragmentAlarmListBinding
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Главный экран: список сохранённых будильников. */
class AlarmListFragment : Fragment() {

    private var _binding: FragmentAlarmListBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AlarmListViewModel by viewModels()
    private var latestAlarms: List<AlarmEntity> = emptyList()

    private val adapter = AlarmAdapter(
        onOpen = { alarm -> openEditor(alarm.id) },
        onToggle = ::toggleAlarm,
        onDelete = { alarm -> confirmDelete(alarm) }
    )

    private var pendingAlarmId: Long? = null
    private val locationPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        val alarm = latestAlarms.find { it.id == pendingAlarmId }
        pendingAlarmId = null
        if (it[android.Manifest.permission.ACCESS_FINE_LOCATION] == true && alarm != null) viewModel.setActive(alarm, true)
        else Toast.makeText(requireContext(), R.string.geo_permission_required, Toast.LENGTH_LONG).show()
    }

    private fun toggleAlarm(alarm: AlarmEntity, active: Boolean) {
        if (active && alarm.scheduleType == ScheduleType.GEO &&
            androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            adapter.notifyItemChanged(adapter.currentList.indexOfFirst { it.id == alarm.id })
            pendingAlarmId = alarm.id
            locationPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        } else viewModel.setActive(alarm, active)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAlarmListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.alarmList.layoutManager = LinearLayoutManager(requireContext())
        binding.alarmList.adapter = adapter
        binding.addButton.setOnClickListener { openEditor(0L) }
        binding.emptyCreateButton.setOnClickListener { openEditor(0L) }

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_templates) {
                showTemplates()
                true
            } else {
                false
            }
        }

        viewModel.alarms.observe(viewLifecycleOwner) { alarms ->
            latestAlarms = alarms
            adapter.submitList(alarms)
            binding.emptyState.isVisible = alarms.isEmpty()
            binding.alarmList.isVisible = alarms.isNotEmpty()
        }

        childFragmentManager.setFragmentResultListener(
            TemplatesBottomSheet.RESULT_KEY,
            viewLifecycleOwner
        ) { _, bundle ->
            val action = bundle.getString(TemplatesBottomSheet.KEY_ACTION)
            if (action == TemplatesBottomSheet.ACTION_APPLY) {
                val json = bundle.getString(TemplatesBottomSheet.KEY_TEMPLATE_JSON)
                if (!json.isNullOrBlank()) {
                    openEditorWithTemplate(json)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        maybeAskExactAlarmPermission()
    }

    private fun openEditor(alarmId: Long) {
        parentFragmentManager.commit {
            replace(R.id.root, AlarmEditorFragment.newInstance(alarmId))
            addToBackStack(null)
        }
    }

    private fun openEditorWithTemplate(templateJson: String) {
        parentFragmentManager.commit {
            replace(R.id.root, AlarmEditorFragment.newInstance(0L, templateJson))
            addToBackStack(null)
        }
    }

    private fun showTemplates() {
        TemplatesBottomSheet.newInstance().show(childFragmentManager, "templates")
    }

    private fun confirmDelete(alarm: AlarmEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.alarm_list_delete_title)
            .setMessage(getString(R.string.alarm_list_delete_text, alarm.title))
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_delete) { _, _ ->
                viewModel.delete(alarm)
                Toast.makeText(requireContext(), R.string.alarm_deleted, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun maybeAskExactAlarmPermission() {
        val context = context ?: return
        val hasTimeAlarm = latestAlarms.any {
            it.isActive && it.scheduleType == ScheduleType.TIME
        }
        if (!hasTimeAlarm) return

        val scheduler = (requireActivity().application as App).alarmScheduler
        if (scheduler.canScheduleExactAlarms()) return

        val prefs = context.getSharedPreferences("geowake_ui", 0)
        if (prefs.getBoolean(KEY_ASKED_EXACT, false)) return
        prefs.edit().putBoolean(KEY_ASKED_EXACT, true).apply()

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.alarm_exact_permission_title)
            .setMessage(R.string.alarm_exact_permission_text)
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_exact_permission_open) { _, _ ->
                openExactAlarmSettings()
            }
            .show()
    }

    private fun openExactAlarmSettings() {
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${requireContext().packageName}")
        )
        runCatching { startActivity(intent) }
    }

    override fun onDestroyView() {
        binding.alarmList.adapter = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val KEY_ASKED_EXACT = "asked_exact_alarm"

        fun newInstance() = AlarmListFragment()
    }
}
