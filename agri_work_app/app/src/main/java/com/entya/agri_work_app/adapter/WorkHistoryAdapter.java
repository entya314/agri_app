package com.entya.agri_work_app.adapter;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.RequestManager;
import com.entya.agri_work_app.R;
import com.entya.agri_work_app.model.WorkHistory;

import java.util.Objects;
import java.util.function.LongConsumer;

public class WorkHistoryAdapter extends ListAdapter<WorkHistory, WorkHistoryAdapter.ViewHolder> {
    private static final DiffUtil.ItemCallback<WorkHistory> RECORD_DIFF =
            new DiffUtil.ItemCallback<WorkHistory>() {
                @Override
                public boolean areItemsTheSame(@NonNull WorkHistory oldItem, @NonNull WorkHistory newItem) {
                    return oldItem.id == newItem.id;
                }

                @Override
                public boolean areContentsTheSame(@NonNull WorkHistory oldItem, @NonNull WorkHistory newItem) {
                    return Objects.equals(oldItem.date, newItem.date)
                            && Objects.equals(oldItem.job, newItem.job)
                            && Objects.equals(oldItem.memo, newItem.memo)
                            && Objects.equals(oldItem.image_path, newItem.image_path)
                            && Objects.equals(oldItem.status, newItem.status);
                }
            };

    private final RequestManager images;
    private final LongConsumer onEdit;
    private final LongConsumer onDelete;

    public WorkHistoryAdapter(RequestManager images, LongConsumer onEdit, LongConsumer onDelete) {
        super(RECORD_DIFF);
        this.images = images;
        this.onEdit = onEdit;
        this.onDelete = onDelete;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_history, parent, false);

        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        WorkHistory item = getItem(position);

        holder.textDate.setText(item.date);
        holder.textJob.setText(item.job);
        holder.textMemo.setText(item.memo);
        holder.textStatus.setText(item.status);
        holder.editButton.setOnClickListener(view -> onEdit.accept(item.id));
        holder.deleteButton.setOnClickListener(view -> onDelete.accept(item.id));

        if (TextUtils.isEmpty(item.image_path)) {
            images.clear(holder.imageView);
        } else {
            images.asBitmap().load(item.image_path).into(holder.imageView);
        }
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        images.clear(holder.imageView);
        super.onViewRecycled(holder);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        TextView textDate;
        TextView textJob;
        TextView textMemo;
        TextView textStatus;
        ImageView imageView;
        ImageButton editButton;
        ImageButton deleteButton;

        public ViewHolder(View itemView) {
            super(itemView);

            textDate = itemView.findViewById(R.id.t_date_i);
            textMemo = itemView.findViewById(R.id.t_memo_i);
            textJob = itemView.findViewById(R.id.t_job_i);
            textStatus = itemView.findViewById(R.id.t_status_i);
            imageView = itemView.findViewById(R.id.t_image);
            editButton = itemView.findViewById(R.id.edit_work_history);
            deleteButton = itemView.findViewById(R.id.delete_work_history);
        }
    }
}