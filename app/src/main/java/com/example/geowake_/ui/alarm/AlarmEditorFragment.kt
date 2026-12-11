package com.example.geowake_.ui.alarm

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import com.example.geowake_.R
import com.example.geowake_.databinding.DialogTemplateNameBinding
import com.example.geowake_.databinding.FragmentAlarmEditorBinding
import com.example.geowake_.ui.map.MapFragment
import com.example.geowake_.ui.map.PlacePickerContract
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.yandex.mapkit.geometry.Point
import kotlin.math.roundToInt

/** Экран создания и изменения будильника. */
class AlarmEditorFragment : Fragment() {

    private var _binding: FragmentAlarmEditorBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AlarmEditorViewModel by viewModels()
    private val placeSearch = PlaceSearchHelper()

    private var rendering = false
    private val soundModes = listOf(SoundMode.STANDARD, SoundMode.DRIVER, SoundMode.GENTLE)

    /** Последний отрисованный черновик — чтобы не перерисовывать форму на каждый символ. */
    private var lastRenderedDraft: AlarmDraft? = null

    private val ringtoneLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            viewModel.update { it.copy(soundUri = uri?.toString()) }
            Toast.makeText(requireContext(), R.string.editor_sound_selected, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener(
            PlacePickerContract.RESULT_KEY,
            this
        ) { _, bundle ->
            PlacePickerContract.bundleToResult(bundle)?.let { result ->
                viewModel.update { draft ->
                    draft.copy(
                        lat = result.lat,
                        lon = result.lon,
                        radius = result.radius,
                        // При выборе точки на карте старый вручную введённый адрес
                        // может не соответствовать новым координатам, поэтому не
                        // сохраняем его, если карта не вернула свой адрес.
                        addressHint = result.addressHint
                            ?: result.placeName
                            ?: "",
                        hasPlace = true
                    )
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAlarmEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolbar()
        setupSchedule()
        setupDays()
        setupHow()
        setupReminder()
        setupActions()

        val alarmId = arguments?.getLong(ARG_ALARM_ID, 0L) ?: 0L
        val templateJson = arguments?.getString(ARG_TEMPLATE_JSON)
        viewModel.load(alarmId, templateJson)

        viewModel.draft.observe(viewLifecycleOwner, ::render)
        viewModel.result.observe(viewLifecycleOwner, ::handleResult)
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupSchedule() {
        binding.scheduleTypeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || rendering) return@addOnButtonCheckedListener
            viewModel.update {
                it.copy(
                    scheduleType = if (checkedId == R.id.scheduleGeoButton) {
                        ScheduleType.GEO
                    } else {
                        ScheduleType.TIME
                    }
                )
            }
        }

        binding.triggerTypeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || rendering) return@addOnButtonCheckedListener
            viewModel.update {
                it.copy(
                    triggerType = if (checkedId == R.id.triggerEnterButton) {
                        TriggerType.ENTER
                    } else {
                        TriggerType.EXIT
                    }
                )
            }
        }

        binding.timeModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || rendering) return@addOnButtonCheckedListener
            viewModel.update {
                it.copy(
                    timeMode = if (checkedId == R.id.timeExactButton) {
                        TimeMode.EXACT
                    } else {
                        TimeMode.RELATIVE
                    }
                )
            }
        }

        binding.pickMapButton.setOnClickListener { openMapPicker() }
        binding.placeSearchButton.setOnClickListener { searchPlace() }

        // Без этих слушателей введённые название и описание не попадали
        // в AlarmDraft: сохранение всегда падало на «Укажите название».
        binding.titleEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            viewModel.update { it.copy(title = text?.toString().orEmpty()) }
        }

        binding.descriptionEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            viewModel.update { it.copy(description = text?.toString().orEmpty()) }
        }

        binding.placeEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            viewModel.update { it.copy(addressHint = text?.toString().orEmpty()) }
        }

        binding.radiusSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                viewModel.update { it.copy(radius = value.roundToInt()) }
            }
        }

        binding.radiusPreset100.setOnClickListener { setRadius(100) }
        binding.radiusPreset500.setOnClickListener { setRadius(500) }
        binding.radiusPreset1000.setOnClickListener { setRadius(1000) }

        binding.timePickButton.setOnClickListener { pickFixedTime() }
        binding.relativeMinutesEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            val minutes = text?.toString()?.toIntOrNull() ?: 0
            viewModel.update { it.copy(relativeMinutes = minutes) }
        }

        binding.relativePreset5.setOnClickListener { setRelativeMinutes(5) }
        binding.relativePreset10.setOnClickListener { setRelativeMinutes(10) }
        binding.relativePreset15.setOnClickListener { setRelativeMinutes(15) }
        binding.relativePreset30.setOnClickListener { setRelativeMinutes(30) }
        binding.relativePreset60.setOnClickListener { setRelativeMinutes(60) }
        binding.relativePreset120.setOnClickListener { setRelativeMinutes(120) }

        binding.windowStartButton.setOnClickListener { pickWindowTime(isStart = true) }
        binding.windowEndButton.setOnClickListener { pickWindowTime(isStart = false) }
        binding.windowClearButton.setOnClickListener {
            viewModel.update { it.copy(windowStart = null, windowEnd = null) }
        }
    }

    private fun setupDays() {
        val chips = mapOf(
            1 to binding.dayMon,
            2 to binding.dayTue,
            3 to binding.dayWed,
            4 to binding.dayThu,
            5 to binding.dayFri,
            6 to binding.daySat,
            7 to binding.daySun
        )
        chips.forEach { (day, chip) ->
            chip.setOnCheckedChangeListener { _, checked ->
                if (rendering) return@setOnCheckedChangeListener
                viewModel.update { draft ->
                    val updated = if (checked) draft.days + day else draft.days - day
                    draft.copy(
                        days = if (draft.scheduleType == ScheduleType.GEO && updated.isEmpty()) {
                            AlarmDraft.ALL_DAYS
                        } else {
                            updated
                        }
                    )
                }
            }
        }

        binding.daysEveryButton.setOnClickListener { setDays(AlarmDraft.ALL_DAYS) }
        binding.daysWorkdaysButton.setOnClickListener { setDays(setOf(1, 2, 3, 4, 5)) }
        binding.daysWeekendButton.setOnClickListener { setDays(setOf(6, 7)) }
        binding.daysOnceButton.setOnClickListener {
            viewModel.update { draft ->
                draft.copy(
                    days = if (draft.scheduleType == ScheduleType.GEO) {
                        AlarmDraft.ALL_DAYS
                    } else {
                        emptySet()
                    }
                )
            }
        }
    }

    private fun setupHow() {
        binding.alarmTypeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || rendering) return@addOnButtonCheckedListener
            viewModel.update {
                it.copy(
                    type = if (checkedId == R.id.alarmTypeButton) {
                        AlarmType.ALARM
                    } else {
                        AlarmType.REMINDER
                    }
                )
            }
        }

        val labels = soundModes.map { AlarmTextFormatter.soundLabel(requireContext(), it) }
        // ArrayAdapter по умолчанию фильтрует по введённому тексту: после setText("Стандартный")
        // в списке остаётся только он. Для выпадающего выбора фильтрация не нужна.
        val soundAdapter = object : ArrayAdapter<String>(
            requireContext(),
            android.R.layout.simple_list_item_1,
            labels
        ) {
            override fun getFilter(): android.widget.Filter = object : android.widget.Filter() {
                override fun performFiltering(constraint: CharSequence?): FilterResults =
                    FilterResults().apply {
                        values = labels
                        count = labels.size
                    }

                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    notifyDataSetChanged()
                }
            }
        }
        binding.soundModeDropdown.setAdapter(soundAdapter)
        binding.soundModeDropdown.setOnItemClickListener { _, _, position, _ ->
            soundModes.getOrNull(position)?.let { mode ->
                viewModel.update { it.copy(soundMode = mode) }
            }
        }

        binding.pickSoundButton.setOnClickListener { openRingtonePicker() }

        binding.vibrateSwitch.setOnCheckedChangeListener { _, checked ->
            if (rendering) return@setOnCheckedChangeListener
            viewModel.update { it.copy(isVibrate = checked) }
        }

        binding.deleteAfterTriggerSwitch.setOnCheckedChangeListener { _, checked ->
            if (rendering) return@setOnCheckedChangeListener
            viewModel.update { it.copy(deleteAfterTrigger = checked) }
        }
    }

    private fun setupReminder() {
        val group = binding.reminderModeGroup
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || rendering) return@addOnButtonCheckedListener
            val mode = if (checkedId == R.id.reminderModeDistanceButton) {
                com.geowake.data.entity.ReminderMode.DISTANCE
            } else {
                com.geowake.data.entity.ReminderMode.TIME
            }
            viewModel.update {
                it.copy(
                    reminderMode = mode,
                    reminderMinutes = if (mode == com.geowake.data.entity.ReminderMode.TIME)
                        setOf(it.reminderMinutes.firstOrNull() ?: 5) else it.reminderMinutes
                )
            }
            val d = viewModel.draft.value
            renderReminderMode(mode, d?.reminderMinutes?.firstOrNull() ?: 5, d?.reminderDistanceMeters ?: 500)
        }

        binding.reminderValueEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            val value = text?.toString()?.toIntOrNull() ?: return@doAfterTextChanged
            viewModel.update { draft ->
                if (draft.reminderMode == com.geowake.data.entity.ReminderMode.DISTANCE) {
                    draft.copy(reminderDistanceMeters = value.coerceIn(100, 10000))
                } else {
                    draft.copy(reminderMinutes = setOf(value.coerceIn(1, 120)))
                }
            }
        }

        binding.snoozeEditText.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            val minutes = text?.toString()?.toIntOrNull() ?: 5
            viewModel.update { it.copy(snoozeMinutes = minutes.coerceIn(1, 60)) }
        }
    }

    private fun renderReminderMode(
        mode: com.geowake.data.entity.ReminderMode,
        minutes: Int,
        distanceMeters: Int
    ) {
        val isDistance = mode == com.geowake.data.entity.ReminderMode.DISTANCE
        // По расстоянию: показываем радиус. По времени: показываем ETA и радиус как резервный.
        binding.etaContainer.isVisible = !isDistance
        binding.radiusContainer.isVisible = true
        binding.radiusFallbackLabel.isVisible = !isDistance
        binding.radiusFallbackHint.isVisible = !isDistance

        binding.reminderValueInputLayout.hint = getString(R.string.editor_reminder_time_hint)
        binding.reminderValueHintText.setText(R.string.editor_reminder_time_help)

        val desired = if (isDistance) distanceMeters.toString() else minutes.toString()
        if (binding.reminderValueEditText.text?.toString() != desired) {
            binding.reminderValueEditText.setText(desired)
        }
    }

    private fun setupActions() {
        binding.saveButton.setOnClickListener { viewModel.save() }
        binding.deleteButton.setOnClickListener { confirmDelete() }
        binding.saveTemplateButton.setOnClickListener { showTemplateNameDialog() }
        setupCollapsibleSections()
    }

    private fun setupCollapsibleSections() {
        fun bindToggle(header: android.view.View, content: android.view.View, icon: android.widget.TextView) {
            header.setOnClickListener {
                val expanded = content.isVisible
                content.isVisible = !expanded
                icon.text = if (expanded) "▼" else "▲"
            }
        }
        bindToggle(binding.whenHeader, binding.whenContent, binding.whenExpandIcon)
        bindToggle(binding.howHeader, binding.howContent, binding.howExpandIcon)
        bindToggle(binding.daysHeader, binding.daysContent, binding.daysExpandIcon)
    }

    private fun render(draft: AlarmDraft) {
        val previous = lastRenderedDraft
        lastRenderedDraft = draft

        rendering = true
        try {
            if (previous?.id != draft.id) {
                binding.toolbar.setTitle(
                    if (draft.id == 0L) R.string.editor_title_new else R.string.editor_title_edit
                )
                binding.deleteButton.isVisible = draft.id != 0L
            }

            // Текстовые поля синхронизируем всегда: пользователь печатает именно в них.
            if (binding.titleEditText.text?.toString() != draft.title) {
                binding.titleEditText.setText(draft.title)
            }
            if (binding.descriptionEditText.text?.toString() != draft.description) {
                binding.descriptionEditText.setText(draft.description)
            }
            if (binding.placeEditText.text?.toString() != draft.addressHint) {
                binding.placeEditText.setText(draft.addressHint)
            }

            // Ввод текста не меняет ни переключатели, ни слайдеры, ни подписи —
            // выходим, не трогая остальные view и не вызывая лишних layout-проходов.
            if (previous != null && !hasStructuralChanges(previous, draft)) return

            val scheduleButton = if (draft.scheduleType == ScheduleType.GEO) {
                R.id.scheduleGeoButton
            } else {
                R.id.scheduleTimeButton
            }
            if (binding.scheduleTypeGroup.checkedButtonId != scheduleButton) {
                binding.scheduleTypeGroup.check(scheduleButton)
            }
            binding.geoContainer.isVisible = draft.scheduleType == ScheduleType.GEO
            binding.timeContainer.isVisible = draft.scheduleType == ScheduleType.TIME

            val triggerButton = if (draft.triggerType == TriggerType.ENTER) {
                R.id.triggerEnterButton
            } else {
                R.id.triggerExitButton
            }
            if (binding.triggerTypeGroup.checkedButtonId != triggerButton) {
                binding.triggerTypeGroup.check(triggerButton)
            }

            binding.placeCoordsText.text = if (draft.hasPlace) {
                getString(R.string.editor_place_selected, draft.lat, draft.lon)
            } else {
                getString(R.string.editor_place_not_selected)
            }

            if (binding.radiusSlider.value != draft.radius.toFloat()) {
                binding.radiusSlider.value = draft.radius.toFloat()
            }
            binding.radiusValue.text = getString(R.string.map_radius_meters, draft.radius)
            when (draft.radius) {
                100 -> binding.radiusPresets.check(R.id.radiusPreset100)
                500 -> binding.radiusPresets.check(R.id.radiusPreset500)
                1000 -> binding.radiusPresets.check(R.id.radiusPreset1000)
                else -> binding.radiusPresets.clearCheck()
            }

            val timeModeButton = if (draft.timeMode == TimeMode.EXACT) {
                R.id.timeExactButton
            } else {
                R.id.timeRelativeButton
            }
            if (binding.timeModeGroup.checkedButtonId != timeModeButton) {
                binding.timeModeGroup.check(timeModeButton)
            }
            binding.relativeContainer.isVisible = draft.timeMode == TimeMode.RELATIVE
            binding.timePickButton.isVisible = draft.timeMode == TimeMode.EXACT
            binding.timePickButton.text = getString(
                R.string.alarm_time_at,
                AlarmTextFormatter.formatTime(draft.fixedHour * 60 + draft.fixedMinute)
            )

            if (binding.relativeMinutesEditText.text?.toString() != draft.relativeMinutes.toString()) {
                binding.relativeMinutesEditText.setText(draft.relativeMinutes.toString())
            }
            when (draft.relativeMinutes) {
                5 -> binding.relativePresets.check(R.id.relativePreset5)
                10 -> binding.relativePresets.check(R.id.relativePreset10)
                15 -> binding.relativePresets.check(R.id.relativePreset15)
                30 -> binding.relativePresets.check(R.id.relativePreset30)
                60 -> binding.relativePresets.check(R.id.relativePreset60)
                120 -> binding.relativePresets.check(R.id.relativePreset120)
                else -> binding.relativePresets.clearCheck()
            }

            setChipChecked(binding.dayMon, 1 in draft.days)
            setChipChecked(binding.dayTue, 2 in draft.days)
            setChipChecked(binding.dayWed, 3 in draft.days)
            setChipChecked(binding.dayThu, 4 in draft.days)
            setChipChecked(binding.dayFri, 5 in draft.days)
            setChipChecked(binding.daySat, 6 in draft.days)
            setChipChecked(binding.daySun, 7 in draft.days)

            val typeButton = if (draft.type == AlarmType.ALARM) {
                R.id.alarmTypeButton
            } else {
                R.id.reminderTypeButton
            }
            if (binding.alarmTypeGroup.checkedButtonId != typeButton) {
                binding.alarmTypeGroup.check(typeButton)
            }

            val soundLabel = AlarmTextFormatter.soundLabel(requireContext(), draft.soundMode)
            if (binding.soundModeDropdown.text?.toString() != soundLabel) {
                binding.soundModeDropdown.setText(soundLabel, false)
            }
            if (binding.vibrateSwitch.isChecked != draft.isVibrate) {
                binding.vibrateSwitch.isChecked = draft.isVibrate
            }
            if (binding.deleteAfterTriggerSwitch.isChecked != draft.deleteAfterTrigger) {
                binding.deleteAfterTriggerSwitch.isChecked = draft.deleteAfterTrigger
            }

            val reminderMode = draft.reminderMode
        binding.reminderModeGroup.check(
            if (reminderMode == com.geowake.data.entity.ReminderMode.DISTANCE) R.id.reminderModeDistanceButton
            else R.id.reminderModeTimeButton
        )
        renderReminderMode(
            reminderMode,
            draft.reminderMinutes.firstOrNull() ?: 5,
            draft.reminderDistanceMeters
        )

            if (binding.snoozeEditText.text?.toString() != draft.snoozeMinutes.toString()) {
                binding.snoozeEditText.setText(draft.snoozeMinutes.toString())
            }

            binding.windowStartButton.text = draft.windowStart?.let {
                getString(R.string.editor_time_window_from, AlarmTextFormatter.formatTime(it))
            } ?: getString(R.string.editor_window_start)
            binding.windowEndButton.text = draft.windowEnd?.let {
                getString(R.string.editor_time_window_to, AlarmTextFormatter.formatTime(it))
            } ?: getString(R.string.editor_window_end)
            binding.windowClearButton.isVisible = draft.windowStart != null || draft.windowEnd != null
        } finally {
            rendering = false
        }
    }

    /**
     * Меняются ли поля, влияющие на переключатели, слайдеры, подписи и видимость
     * секций. Название/описание/адрес сюда не входят — их достаточно обновить в EditText.
     */
    private fun hasStructuralChanges(previous: AlarmDraft, current: AlarmDraft): Boolean =
        previous.id != current.id ||
            previous.scheduleType != current.scheduleType ||
            previous.triggerType != current.triggerType ||
            previous.hasPlace != current.hasPlace ||
            previous.lat != current.lat ||
            previous.lon != current.lon ||
            previous.radius != current.radius ||
            previous.timeMode != current.timeMode ||
            previous.fixedHour != current.fixedHour ||
            previous.fixedMinute != current.fixedMinute ||
            previous.relativeMinutes != current.relativeMinutes ||
            previous.days != current.days ||
            previous.type != current.type ||
            previous.soundMode != current.soundMode ||
            previous.isVibrate != current.isVibrate ||
            previous.deleteAfterTrigger != current.deleteAfterTrigger ||
            previous.reminderMode != current.reminderMode ||
            previous.reminderMinutes != current.reminderMinutes ||
            previous.reminderDistanceMeters != current.reminderDistanceMeters ||
            previous.snoozeMinutes != current.snoozeMinutes ||
            previous.windowStart != current.windowStart ||
            previous.windowEnd != current.windowEnd

    private fun setChipChecked(chip: com.google.android.material.chip.Chip, checked: Boolean) {
        if (chip.isChecked != checked) {
            chip.isChecked = checked
        }
    }

    private fun setRadius(radius: Int) {
        viewModel.update { it.copy(radius = radius) }
    }

    private fun setRelativeMinutes(minutes: Int) {
        viewModel.update { it.copy(relativeMinutes = minutes) }
    }

    private fun setDays(days: Set<Int>) {
        viewModel.update { it.copy(days = days) }
    }

    private fun pickFixedTime() {
        val draft = viewModel.draft.value ?: return
        MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(draft.fixedHour)
            .setMinute(draft.fixedMinute)
            .setTitleText(R.string.editor_time_pick)
            .build()
            .apply {
                addOnPositiveButtonClickListener {
                    viewModel.update {
                        it.copy(fixedHour = hour, fixedMinute = minute)
                    }
                }
            }
            .show(childFragmentManager, "fixed_time")
    }

    private fun pickWindowTime(isStart: Boolean) {
        val draft = viewModel.draft.value ?: return
        val minutes = if (isStart) draft.windowStart ?: (9 * 60) else draft.windowEnd ?: (18 * 60)
        MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(minutes / 60)
            .setMinute(minutes % 60)
            .setTitleText(if (isStart) R.string.editor_window_start else R.string.editor_window_end)
            .build()
            .apply {
                addOnPositiveButtonClickListener {
                    val selected = hour * 60 + minute
                    viewModel.update { current ->
                        if (isStart) {
                            current.copy(windowStart = selected)
                        } else {
                            current.copy(windowEnd = selected)
                        }
                    }
                }
            }
            .show(childFragmentManager, if (isStart) "window_start" else "window_end")
    }

    private fun openRingtonePicker() {
        val draft = viewModel.draft.value ?: return
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            )
            draft.soundUri?.let {
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
            }
        }
        runCatching { ringtoneLauncher.launch(intent) }
    }

    private fun openMapPicker() {
        val draft = viewModel.draft.value ?: return
        val args = PlacePickerContract.Args(
            lat = draft.lat.takeIf { draft.hasPlace },
            lon = draft.lon.takeIf { draft.hasPlace },
            radius = draft.radius,
            addressHint = draft.addressHint.takeIf { it.isNotBlank() },
            placeName = draft.title.takeIf { it.isNotBlank() }
        )
        parentFragmentManager.commit {
            replace(R.id.root, MapFragment.newInstance(args))
            addToBackStack(null)
        }
    }

    private fun searchPlace() {
        if (_binding == null) return
        val query = binding.placeEditText.text?.toString()?.trim().orEmpty()
        if (query.isBlank()) return

        val draft = viewModel.draft.value ?: return
        val center = if (draft.hasPlace) {
            Point(draft.lat, draft.lon)
        } else {
            Point(AlarmDraft.DEFAULT_LAT, AlarmDraft.DEFAULT_LON)
        }

        binding.placeSearchButton.isEnabled = false
        binding.placeSearchButton.setText(R.string.editor_searching)

        placeSearch.search(
            query = query,
            center = center,
            onResult = { result ->
                if (_binding != null) {
                    binding.placeSearchButton.isEnabled = true
                    binding.placeSearchButton.setText(R.string.editor_place_search)
                    viewModel.update { current ->
                        current.copy(
                            lat = result.lat,
                            lon = result.lon,
                            hasPlace = true,
                            addressHint = result.address
                                ?: result.name
                                ?: query
                        )
                    }
                }
            },
            onError = { error ->
                if (_binding != null) {
                    binding.placeSearchButton.isEnabled = true
                    binding.placeSearchButton.setText(R.string.editor_place_search)
                    android.util.Log.w("AlarmEditor", "Place search failed: $error")
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.editor_search_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    private fun confirmDelete() {
        val draft = viewModel.draft.value ?: return
        if (draft.id == 0L) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.alarm_list_delete_title)
            .setMessage(getString(R.string.alarm_list_delete_text, draft.title))
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_delete) { _, _ -> viewModel.delete() }
            .show()
    }

    private fun showTemplateNameDialog() {
        val dialogBinding = DialogTemplateNameBinding.inflate(layoutInflater)
        val draft = viewModel.draft.value
        dialogBinding.nameEditText.setText(
            draft?.title?.takeIf { it.isNotBlank() }
                ?: getString(R.string.editor_template_default)
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.alarm_template_save)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.alarm_cancel, null)
            .setPositiveButton(R.string.alarm_save) { _, _ ->
                viewModel.saveAsTemplate(dialogBinding.nameEditText.text?.toString().orEmpty())
            }
            .show()
    }

    private fun handleResult(result: AlarmEditorViewModel.EditorResult?) {
        when (result) {
            null -> Unit
            is AlarmEditorViewModel.EditorResult.Saved -> {
                viewModel.clearResult()
                Toast.makeText(requireContext(), R.string.alarm_saved, Toast.LENGTH_SHORT).show()
                parentFragmentManager.popBackStack()
            }

            AlarmEditorViewModel.EditorResult.Deleted -> {
                viewModel.clearResult()
                Toast.makeText(requireContext(), R.string.alarm_deleted, Toast.LENGTH_SHORT).show()
                parentFragmentManager.popBackStack()
            }

            is AlarmEditorViewModel.EditorResult.Message -> {
                viewModel.clearResult()
                Toast.makeText(requireContext(), result.text, Toast.LENGTH_LONG).show()
            }

            is AlarmEditorViewModel.EditorResult.TemplateSaved -> {
                viewModel.clearResult()
                Toast.makeText(
                    requireContext(),
                    getString(R.string.alarm_template_saved, result.name),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroyView() {
        placeSearch.cancel()
        // View уничтожена — следующий render обязан заполнить её заново.
        lastRenderedDraft = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_ALARM_ID = "arg_alarm_id"
        private const val ARG_TEMPLATE_JSON = "arg_template_json"

        fun newInstance(alarmId: Long, templateJson: String? = null): AlarmEditorFragment =
            AlarmEditorFragment().apply {
                arguments = Bundle().apply {
                    putLong(ARG_ALARM_ID, alarmId)
                    templateJson?.let { putString(ARG_TEMPLATE_JSON, it) }
                }
            }
    }
}
