package com.myra.ai;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Chat history list: user (right), AI (left), system notes (centre). */
public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {
    private final List<ChatMessage> items = new ArrayList<>();
    private final DateFormat timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT);

    public void setAll(List<ChatMessage> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    public void add(ChatMessage m) {
        items.add(m);
        notifyItemInserted(items.size() - 1);
    }

    public void clear() {
        items.clear();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        ChatMessage m = items.get(position);
        h.message.setText(m.text);
        h.meta.setText(timeFormat.format(new Date(m.time)));

        LinearLayout.LayoutParams mp = (LinearLayout.LayoutParams) h.message.getLayoutParams();
        LinearLayout.LayoutParams tp = (LinearLayout.LayoutParams) h.meta.getLayoutParams();
        if (ChatMessage.USER.equals(m.role)) {
            mp.gravity = Gravity.END;
            tp.gravity = Gravity.END;
            h.message.setBackgroundResource(R.drawable.bg_bubble_user);
            h.message.setTextSize(15f);
            h.message.setAlpha(1f);
        } else if (ChatMessage.AI.equals(m.role)) {
            mp.gravity = Gravity.START;
            tp.gravity = Gravity.START;
            h.message.setBackgroundResource(R.drawable.bg_bubble_ai);
            h.message.setTextSize(15f);
            h.message.setAlpha(1f);
        } else {
            mp.gravity = Gravity.CENTER_HORIZONTAL;
            tp.gravity = Gravity.CENTER_HORIZONTAL;
            h.message.setBackgroundResource(R.drawable.bg_chip);
            h.message.setTextSize(13f);
            h.message.setAlpha(0.9f);
        }
        h.message.setLayoutParams(mp);
        h.meta.setLayoutParams(tp);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView message;
        final TextView meta;

        VH(@NonNull View v) {
            super(v);
            message = v.findViewById(R.id.tvMessage);
            meta = v.findViewById(R.id.tvMeta);
        }
    }
}
