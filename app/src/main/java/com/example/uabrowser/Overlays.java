package com.example.uabrowser;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Lớp phủ màn hình: thêm, kéo, chỉnh cỡ, xóa, lưu và mở lại theo tên. */
public class Overlays {
    private final Activity activity;
    private final FrameLayout layer;
    private final SharedPreferences saved;
    private final float d;

    public Overlays(Activity a, FrameLayout layer) {
        activity = a;
        this.layer = layer;
        saved = a.getSharedPreferences("layouts", 0);
        d = a.getResources().getDisplayMetrics().density;
        restore(saved.getString("_last", ""));
    }

    public void add() {
        layer.setVisibility(View.VISIBLE);
        addBox(40 * d, 60 * d, (int) (220 * d), (int) (160 * d));
    }

    public void toggle() {
        layer.setVisibility(layer.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    public void persist() {
        saved.edit().putString("_last", snapshot()).apply();
    }

    void addBox(float x, float y, int w, int h) {
        Box box = new Box(activity);
        layer.addView(box, new FrameLayout.LayoutParams(w, h));
        box.setX(x);
        box.setY(y);
    }

    String snapshot() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < layer.getChildCount(); i++) {
            View v = layer.getChildAt(i);
            s.append(v.getX()).append(',').append(v.getY()).append(',')
             .append(v.getLayoutParams().width).append(',').append(v.getLayoutParams().height).append(';');
        }
        return s.toString();
    }

    void restore(String s) {
        layer.removeAllViews();
        layer.setVisibility(View.VISIBLE);
        for (String part : s.split(";")) {
            String[] p = part.split(",");
            if (p.length == 4) addBox(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        }
    }

    public void save() {
        final EditText name = new EditText(activity);
        name.setHint("Tên bộ lớp phủ");
        new AlertDialog.Builder(activity).setTitle("Lưu lớp phủ").setView(name)
            .setPositiveButton("Lưu", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) {
                    String n = name.getText().toString().trim();
                    if (n.length() == 0 || n.equals("_last")) n = "Bộ " + (saved.getAll().size() + 1);
                    saved.edit().putString(n, snapshot()).apply();
                    Toast.makeText(activity, "Đã lưu " + n, Toast.LENGTH_SHORT).show();
                }
            }).setNegativeButton("Hủy", null).show();
    }

    public void open() {
        ArrayList<String> list = new ArrayList<String>(saved.getAll().keySet());
        list.remove("_last");
        Collections.sort(list);
        if (list.isEmpty()) { Toast.makeText(activity, "Chưa có bộ nào được lưu", Toast.LENGTH_SHORT).show(); return; }
        final String[] names = list.toArray(new String[0]);
        new AlertDialog.Builder(activity).setTitle("Chọn bộ lớp phủ")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, final int i) {
                    new AlertDialog.Builder(activity).setTitle(names[i])
                        .setPositiveButton("Mở", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface y, int w) { restore(saved.getString(names[i], "")); }
                        }).setNegativeButton("Xóa", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface y, int w) { saved.edit().remove(names[i]).apply(); }
                        }).show();
                }
            }).show();
    }

    class Box extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float lastX, lastY;
        boolean resizing;
        Box(Context c) { super(c); setBackgroundColor(0xFF14161A); }

        @Override protected void onDraw(Canvas c) {
            p.setColor(0xFF9AA0A8);
            p.setTextSize(22 * d);
            c.drawText("×", getWidth() - 24 * d, 24 * d, p);
            c.drawText("◢", getWidth() - 24 * d, getHeight() - 8 * d, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (e.getX() > getWidth() - 40 * d && e.getY() < 40 * d) { layer.removeView(this); return true; }
                resizing = e.getX() > getWidth() - 48 * d && e.getY() > getHeight() - 48 * d;
                bringToFront();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - lastX, dy = e.getRawY() - lastY;
                if (resizing) {
                    ViewGroup.LayoutParams lp = getLayoutParams();
                    lp.width = Math.max((int)(80 * d), lp.width + (int)dx);
                    lp.height = Math.max((int)(60 * d), lp.height + (int)dy);
                    setLayoutParams(lp);
                } else {
                    setX(getX() + dx);
                    setY(getY() + dy);
                }
            }
            lastX = e.getRawX();
            lastY = e.getRawY();
            return true;
        }
    }
}
