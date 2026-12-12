package com.example.geowake_.ui.alarm

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import com.example.geowake_.ui.map.MapFragment
import com.example.geowake_.ui.map.PlacePickerContract
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Главный экран: список сохранённых будильников. */
class AlarmListFragment : Fragment() {

    private var _binding: FragmentAlarmListBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AlarmListViewModel by viewModels()
    private var latestAlarms: List<AlarmEntity> = emptyList()

    /**
     * Оптимистичные состояния после тапа по тумблеру.
     * Нужны, чтобы старое значение из Room (пока БД пишет) не "откатывало" switch.
     */
    private val pendingActive = mutableMapOf<Long, Boolean>()

    /** Проверяем разрешения один раз на загрузку списка, а не на каждое изменение. */
    private var permissionsChecked = false

    private val adapter: AlarmAdapter by lazy {
        AlarmAdapter(
            onOpen = { alarm -> openEditor(alarm.id) },
            onToggle = { alarm, active -> onToggleAlarm(alarm, active) },
            onDelete = { alarm -> confirmDelete(alarm) }
        )
    }

    private fun onToggleAlarm(alarm: AlarmEntity, active: Boolean) {
        pendingActive[alarm.id] = active
        applyList(latestAlarms)
        viewModel.setActive(alarm, active)
    }

    /** Применяет список из БД, но не затирает только что переключённые тумблеры. */
    private fun applyList(alarms: List<AlarmEntity>) {
        // Когда Room подтвердил новое состояние — снимаем "замок".
        if (pendingActive.isNotEmpty()) {
            val byId = alarms.associateBy { it.id }
            pendingActive.entries.removeAll { (id, desired) ->
                byId[id]?.isActive == desired
            }
        }

        // Если оптимистичных состояний нет, отдаём список без копирования.
        latestAlarms = if (pendingActive.isEmpty()) {
            alarms
        } else {
            alarms.map { alarm ->
                val desired = pendingActive[alarm.id]
                if (desired != null && alarm.isActive != desired) {
                    alarm.copy(isActive = desired)
                } else {
                    alarm
                }
            }
        }

        adapter.submitList(latestAlarms)
        binding.emptyState.isVisible = latestAlarms.isEmpty()
        binding.alarmList.isVisible = latestAlarms.isNotEmpty()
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
        binding.alarmList.setHasFixedSize(true)
        binding.alarmList.adapter = adapter
        binding.addButton.setOnClickListener { openEditor(0L) }
        binding.emptyCreateButton.setOnClickListener { openEditor(0L) }

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_templates -> {
                    showTemplates()
                    true
                }
                R.id.action_map -> {
                    openMap()
                    true
                }
                else -> false
            }
        }

        viewModel.alarms.observe(viewLifecycleOwner) { alarms ->
            applyList(alarms)
            // Первый onResume может сработать раньше, чем LiveData отдаст
            // список из Room. Поэтому проверяем разрешения и здесь — но только
            // для первой порции данных, чтобы не дёргать систему при каждом тумблере.
            if (!permissionsChecked) {
                permissionsChecked = true
                maybeAskPermissions()
            }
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
        maybeAskPermissions()
    }

    private fun openEditor(alarmId: Long) {
        parentFragmentManager.commit {
            replace(R.id.root, AlarmEditorFragment.newInstance(alarmId))
            addToBackStack(null)
        }
    }

    /** Показывает карту с текущим местоположением пользователя. */
    private fun openMap() {
        parentFragmentManager.commit {
            replace(
                R.id.root,
                MapFragment.newInstance(PlacePickerContract.Args(viewOnly = true))
            )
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

    /** Спрашивает разрешения по одному, чтобы диалоги не накладывались. */
    private fun maybeAskPermissions() {
        if (maybeAskExactAlarmPermission()) return
        maybeAskFullScreenPermission()
    }

    private fun maybeAskExactAlarmPermission(): Boolean {
        val context = context ?: return false
        val hasTimeAlarm = latestAlarms.any {
            it.isActive && it.scheduleType == ScheduleType.TIME
        }
        if (!hasTimeAlarm) return false

        val scheduler = (requireActivity().application as App).alarmScheduler
        if (scheduler.canScheduleExactAlarms()) return false

        val prefs = context.getSharedPreferences("geowake_ui", 0)
        if (prefs.getBoolean(KEY_ASKED_EXACT, false)) return false
        prefs.edit().putBoolean(KEY_ASKED_EXACT, true).apply()

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.alarm_exact_permission_title)
            .setMessage(R.string.alarm_exact_permission_text)
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_exact_permission_open) { _, _ ->
                openExactAlarmSettings()
            }
            .show()
        return true
    }

    /**
     * Android 14+ по умолчанию запрещает показ активности поверх
     * заблокированного экрана. Без этого разрешения будильник
     * ограничится уведомлением.
     */
    private fun maybeAskFullScreenPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val context = context ?: return
        if (latestAlarms.none { it.isActive }) return

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.canUseFullScreenIntent()) return

        val prefs = context.getSharedPreferences("geowake_ui", 0)
        if (prefs.getBoolean(KEY_ASKED_FULLSCREEN, false)) return
        prefs.edit().putBoolean(KEY_ASKED_FULLSCREEN, true).apply()

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.alarm_fullscreen_permission_title)
            .setMessage(R.string.alarm_fullscreen_permission_text)
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_exact_permission_open) { _, _ ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return@setPositiveButton
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:${requireContext().packageName}")
                        )
                    )
                }
            }
            .show()
    }

    private fun openExactAlarmSettings() {
        // Константа появилась в API 31; на более старых версиях метод
        // не вызывается, потому что canScheduleExactAlarms() всегда true.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${requireContext().packageName}")
        )
        runCatching { startActivity(intent) }
    }

    override fun onDestroyView() {
        binding.alarmList.adapter = null
        permissionsChecked = false
        pendingActive.clear()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val KEY_ASKED_EXACT = "asked_exact_alarm"
        private const val KEY_ASKED_FULLSCREEN = "asked_fullscreen_intent"

        fun newInstance() = AlarmListFragment()
    }
}
