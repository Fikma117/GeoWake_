package com.example.geowake_.ui.alarm

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geowake_.R
import com.example.geowake_.databinding.ItemAlarmBinding
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType

/** Карточка будильника в списке. */
class AlarmAdapter(
    private val onOpen: (AlarmEntity) -> Unit,
    private val onToggle: (AlarmEntity, Boolean) -> Unit,
    private val onDelete: (AlarmEntity) -> Unit
) : ListAdapter<AlarmEntity, AlarmAdapter.AlarmViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlarmViewHolder {
        val binding = ItemAlarmBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AlarmViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AlarmViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AlarmViewHolder(
        private val binding: ItemAlarmBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private val context = binding.root.context
        // Цвета ресурсов не меняются — читаем по одному разу на ViewHolder.
        private val activeColor = context.getColor(R.color.accent)
        private val inactiveColor = context.getColor(R.color.text_secondary)

        /** Текущий элемент: click-слушатели создаются один раз, а не при каждом bind. */
        private var boundAlarm: AlarmEntity? = null

        /**
         * Слушатель тоже создаётся один раз. Позицию берём на момент тапа,
         * потому что после обновления списка ViewHolder может быть переиспользован.
         */
        private val toggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
            val pos = bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                val current = getItem(pos)
                if (isChecked != current.isActive) {
                    onToggle(current, isChecked)
                }
            }
        }

        init {
            binding.root.setOnClickListener { boundAlarm?.let(onOpen) }
            binding.deleteButton.setOnClickListener { boundAlarm?.let(onDelete) }
        }

        fun bind(alarm: AlarmEntity) {
            boundAlarm = alarm
            binding.titleText.text = alarm.title

            val schedule = AlarmTextFormatter.timeLabel(context, alarm)
            val days = AlarmTextFormatter.daysLabel(context, alarm)
            binding.subtitleText.text = "$schedule · $days"

            val type = AlarmTextFormatter.typeLabel(context, alarm)
            val sound = AlarmTextFormatter.soundLabel(context, alarm.soundMode)
            val repeat = AlarmTextFormatter.repeatLabel(context, alarm)
            binding.detailsText.text = buildString {
                append(type)
                append(" · ")
                append(sound)
                repeat?.let {
                    append(" · ")
                    append(it)
                }
            }

            val next = AlarmTextFormatter.nextLabel(context, alarm)
            binding.nextText.text = next ?: if (alarm.scheduleType == ScheduleType.GEO) {
                AlarmTextFormatter.placeLabel(alarm)
            } else {
                context.getString(R.string.alarm_inactive)
            }
            binding.nextText.setTextColor(if (alarm.isActive) activeColor else inactiveColor)

            binding.accentBar.alpha = if (alarm.isActive) 1f else 0.25f

            // Снимаем слушатель перед программной установкой, чтобы она не считалась тапом.
            binding.activeSwitch.setOnCheckedChangeListener(null)
            binding.activeSwitch.isChecked = alarm.isActive
            binding.activeSwitch.jumpDrawablesToCurrentState()
            binding.activeSwitch.setOnCheckedChangeListener(toggleListener)
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<AlarmEntity>() {
            override fun areItemsTheSame(oldItem: AlarmEntity, newItem: AlarmEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: AlarmEntity, newItem: AlarmEntity): Boolean =
                oldItem == newItem
        }
    }
}
