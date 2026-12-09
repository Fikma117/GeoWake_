package com.example.geowake_.ui.alarm

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geowake_.databinding.BottomSheetTemplatesBinding
import com.example.geowake_.databinding.ItemTemplateBinding
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.TemplateEntity
import com.geowake.data.template.AlarmTemplateMapper
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/** Нижняя шторка со списком сохранённых шаблонов. */
class TemplatesBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetTemplatesBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AlarmListViewModel by viewModels()
    private val adapter = TemplateAdapter(
        onApply = { template -> sendResult(ACTION_APPLY, template) },
        onDelete = { template -> viewModel.deleteTemplate(template) }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTemplatesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.templatesList.layoutManager = LinearLayoutManager(requireContext())
        binding.templatesList.adapter = adapter
        binding.closeButton.setOnClickListener { dismiss() }

        viewModel.templates.observe(viewLifecycleOwner) { templates ->
            adapter.submitList(templates)
            binding.emptyText.visibility = if (templates.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun sendResult(action: String, template: TemplateEntity) {
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply {
                putString(KEY_ACTION, action)
                putLong(KEY_TEMPLATE_ID, template.id)
                putString(KEY_TEMPLATE_JSON, template.dataJson)
                putString(KEY_TEMPLATE_NAME, template.name)
            }
        )
        dismiss()
    }

    override fun onDestroyView() {
        binding.templatesList.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private class TemplateAdapter(
        private val onApply: (TemplateEntity) -> Unit,
        private val onDelete: (TemplateEntity) -> Unit
    ) : ListAdapter<TemplateEntity, TemplateAdapter.TemplateViewHolder>(DIFF) {

        /** JSON шаблона неизменен — разбираем один раз, а не при каждом бинде. */
        private val parsedTemplates = HashMap<Long, AlarmEntity?>()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TemplateViewHolder {
            val binding = ItemTemplateBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return TemplateViewHolder(binding, onApply, onDelete)
        }

        override fun onBindViewHolder(holder: TemplateViewHolder, position: Int) {
            val template = getItem(position)
            val alarm = if (parsedTemplates.containsKey(template.id)) {
                parsedTemplates[template.id]
            } else {
                AlarmTemplateMapper.fromJson(template.dataJson)
                    .also { parsedTemplates[template.id] = it }
            }
            holder.bind(template, alarm)
        }

        class TemplateViewHolder(
            private val binding: ItemTemplateBinding,
            private val onApply: (TemplateEntity) -> Unit,
            private val onDelete: (TemplateEntity) -> Unit
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(template: TemplateEntity, alarm: AlarmEntity?) {
                val context = binding.root.context
                binding.nameText.text = template.name
                binding.detailsText.text = if (alarm != null) {
                    val schedule = AlarmTextFormatter.timeLabel(context, alarm)
                    val days = AlarmTextFormatter.daysLabel(context, alarm)
                    "$schedule · $days"
                } else {
                    "Не удалось прочитать шаблон"
                }

                binding.applyButton.setOnClickListener { onApply(template) }
                binding.root.setOnClickListener { onApply(template) }
                binding.deleteButton.setOnClickListener { onDelete(template) }
            }
        }

        private companion object {
            val DIFF = object : DiffUtil.ItemCallback<TemplateEntity>() {
                override fun areItemsTheSame(
                    oldItem: TemplateEntity,
                    newItem: TemplateEntity
                ): Boolean = oldItem.id == newItem.id

                override fun areContentsTheSame(
                    oldItem: TemplateEntity,
                    newItem: TemplateEntity
                ): Boolean = oldItem == newItem
            }
        }
    }

    companion object {
        const val RESULT_KEY = "templates_bottom_sheet_result"
        const val KEY_ACTION = "action"
        const val KEY_TEMPLATE_ID = "template_id"
        const val KEY_TEMPLATE_JSON = "template_json"
        const val KEY_TEMPLATE_NAME = "template_name"
        const val ACTION_APPLY = "apply"
        const val ACTION_DELETE = "delete"

        fun newInstance() = TemplatesBottomSheet()
    }
}
