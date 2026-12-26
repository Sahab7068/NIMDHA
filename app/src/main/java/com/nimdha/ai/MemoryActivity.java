package com.nimdha.ai;

import android.graphics.Paint;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.List;

public class MemoryActivity extends AppCompatActivity {
    private EditText etNewEntry;
    private LinearLayout taskContainer, memContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_memory);

        etNewEntry = findViewById(R.id.etNewEntry);
        taskContainer = findViewById(R.id.taskContainer);
        memContainer = findViewById(R.id.memContainer);
        Button btnAddTask = findViewById(R.id.btnAddTask);
        Button btnAddMem = findViewById(R.id.btnAddMem);

        btnAddTask.setOnClickListener(v -> {
            String t = etNewEntry.getText().toString().trim();
            if (t.isEmpty()) return;
            MemoryStore.addTask(this, t);
            etNewEntry.setText("");
            render();
        });

        btnAddMem.setOnClickListener(v -> {
            String m = etNewEntry.getText().toString().trim();
            if (m.isEmpty()) return;
            MemoryStore.addMemory(this, m);
            etNewEntry.setText("");
            render();
        });

        render();
    }

    private void render() {
        taskContainer.removeAllViews();
        memContainer.removeAllViews();

        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        List<MemoryStore.TaskItem> tasks = MemoryStore.getTasks(this);
        if (tasks.isEmpty()) {
            addEmptyRow(taskContainer, "Koi task nahi hai. Voice ya +Task se add karein.");
        } else {
            for (int i = 0; i < tasks.size(); i++) {
                final int idx = i;
                MemoryStore.TaskItem item = tasks.get(i);
                TextView tv = new TextView(this);
                tv.setText((item.done ? "[✓] " : "[ ] ") + item.title);
                tv.setTextColor(ContextCompat.getColor(this, item.done ? R.color.text_dim : R.color.text_main));
                if (item.done) {
                    tv.setPaintFlags(tv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                }
                tv.setBackgroundResource(R.drawable.bg_hud_panel);
                tv.setPadding(pad, pad, pad, pad);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = pad / 2;
                tv.setOnClickListener(v -> {
                    MemoryStore.toggleTask(this, idx);
                    render();
                });
                tv.setOnLongClickListener(v -> {
                    MemoryStore.deleteTask(this, idx);
                    Toast.makeText(this, "Task delete kar diya", Toast.LENGTH_SHORT).show();
                    render();
                    return true;
                });
                taskContainer.addView(tv, lp);
            }
        }

        List<String> mems = MemoryStore.getMemories(this);
        if (mems.isEmpty()) {
            addEmptyRow(memContainer, "Koi saved memory nahi hai. Boliye 'Yaad rakho...'");
        } else {
            for (int i = 0; i < mems.size(); i++) {
                final int idx = i;
                TextView tv = new TextView(this);
                tv.setText("• " + mems.get(i));
                tv.setTextColor(ContextCompat.getColor(this, R.color.text_main));
                tv.setBackgroundResource(R.drawable.bg_hud_panel);
                tv.setPadding(pad, pad, pad, pad);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = pad / 2;
                tv.setOnLongClickListener(v -> {
                    MemoryStore.deleteMemory(this, idx);
                    Toast.makeText(this, "Memory delete kar di", Toast.LENGTH_SHORT).show();
                    render();
                    return true;
                });
                memContainer.addView(tv, lp);
            }
        }
    }

    private void addEmptyRow(LinearLayout parent, String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_dim));
        tv.setTextSize(13f);
        parent.addView(tv);
    }
}
