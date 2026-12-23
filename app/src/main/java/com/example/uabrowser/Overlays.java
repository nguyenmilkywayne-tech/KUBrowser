package com.example.uabrowser;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Lớp phủ: kéo, chỉnh cỡ, màu, độ mờ, ảnh, khóa để bấm xuyên qua, tự mở theo địa chỉ. */
public class Overlays {
    private final Activity activity;
    private final FrameLayout layer;
    private final SharedPreferences saved, rules, state;
    private final Runnable pickImage;
    private final float d;
    private boolean locked;
    private Box picking;
    private String autoName;      // bộ đang được mở tự động
    private String manual = "";   // bố cục tay trước khi tự mở
    private String url = "";

    public Overlays(Activity a, FrameLayout layer, Runnable pickImage) {
        activity = a;
        this.layer = layer;
        this.pickImage = pickImage;
        saved = a.getSharedPreferences("layouts", 0);
        rules = a.getSharedPreferences("layout_rules", 0);
        state = a.getSharedPreferences("layout_state", 0);
        d = a.getResources().getDisplayMetrics().density;
        locked = state.getBoolean("locked", false);
        restore(saved.getString("_last", ""));
    }

    public boolean isLocked() { return locked; }

    public void toggleLock() {
        locked = !locked;
        state.edit().putBoolean("locked", locked).apply();
        for (int i = 0; i < layer.getChildCount(); i++) layer.getChildAt(i).invalidate();
        toast(locked ? "Đã khóa: bấm xuyên qua lớp phủ" : "Đã mở khóa để chỉnh sửa");
    }

    public void add() {
        layer.setVisibility(View.VISIBLE);
        if (locked) toggleLock();
        addBox(40 * d, 60 * d, (int) (220 * d), (int) (160 * d), 0xFF14161A, 100, "");
    }

    public void toggle() {
        layer.setVisibility(layer.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    public void persist() {
        saved.edit().putString("_last", autoName == null ? snapshot() : manual).apply();
    }

    /** Gọi khi địa chỉ thay đổi: mở bộ lớp phủ đã gắn với trang đó. */
    public void match(String address) {
        url = address == null ? "" : address;
        String best = null;
        int len = 0;
        for (Map.Entry<String, ?> e : rules.getAll().entrySet()) {
            String key = e.getKey();
            if (key.length() > len && url.toLowerCase().contains(key) && saved.contains(e.getValue().toString())) {
                best = e.getValue().toString();
                len = key.length();
            }
        }
        if (best != null && !best.equals(autoName)) {
            if (autoName == null) manual = snapshot();
            autoName = best;
            restore(saved.getString(best, ""));
        } else if (best == null && autoName != null) {
            autoName = null;
            restore(manual);
        }
    }

    public void autoRule() {
        final String[] names = names();
        if (names.length == 0) { toast("Hãy lưu một bộ lớp phủ trước"); return; }
        final EditText key = new EditText(activity);
        String host = Uri.parse(url).getHost();
        key.setText(host == null ? "" : host);
        key.setHint("Một phần địa chỉ, ví dụ: trang.com/dangky");
        new AlertDialog.Builder(activity).setTitle("Địa chỉ có chứa").setView(key)
            .setPositiveButton("Chọn bộ", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) {
                    final String k = key.getText().toString().trim().toLowerCase();
                    if (k.length() == 0) return;
                    new AlertDialog.Builder(activity).setTitle("Tự mở bộ nào?")
                        .setItems(names, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface y, int i) {
                                rules.edit().putString(k, names[i]).apply();
                                match(url);
                                toast("Đã cài tự động");
                            }
                        }).show();
                }
            })
            .setNeutralButton("Xóa quy tắc này", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) {
                    rules.edit().remove(key.getText().toString().trim().toLowerCase()).apply();
                    match(url);
                }
            }).setNegativeButton("Hủy", null).show();
    }

    public void setImage(Uri uri) {
        if (uri == null || picking == null) return;
        String name = "overlay_" + System.currentTimeMillis();
        try {
            InputStream in = activity.getContentResolver().openInputStream(uri);
            OutputStream out = activity.openFileOutput(name, 0);
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            in.close();
            out.close();
        } catch (Exception e) { toast("Không đọc được ảnh"); return; }
        picking.setImage(name);
    }

    private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_SHORT).show(); }

    private void addBox(float x, float y, int w, int h, int color, int alpha, String image) {
        Box box = new Box(activity);
        box.color = color;
        box.opacity = alpha;
        box.setImage(image);
        layer.addView(box, new FrameLayout.LayoutParams(w, h));
        box.setX(x);
        box.setY(y);
    }

    private String snapshot() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < layer.getChildCount(); i++) {
            Box b = (Box) layer.getChildAt(i);
            s.append(b.getX()).append(',').append(b.getY()).append(',')
             .append(b.getLayoutParams().width).append(',').append(b.getLayoutParams().height).append(',')
             .append(b.color).append(',').append(b.opacity).append(',').append(b.image).append(';');
        }
        return s.toString();
    }

    private void restore(String s) {
        layer.removeAllViews();
        layer.setVisibility(View.VISIBLE);
        for (String part : s.split(";")) {
            String[] p = part.split(",", -1);
            if (p.length < 4) continue;
            addBox(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                p.length > 4 ? Integer.parseInt(p[4]) : 0xFF14161A,
                p.length > 5 ? Integer.parseInt(p[5]) : 100,
                p.length > 6 ? p[6] : "");
        }
    }

    private String[] names() {
        ArrayList<String> list = new ArrayList<String>(saved.getAll().keySet());
        list.remove("_last");
        Collections.sort(list);
        return list.toArray(new String[0]);
    }

    public void save() {
        final EditText name = new EditText(activity);
        name.setHint("Tên bộ lớp phủ (trùng tên sẽ ghi đè)");
        new AlertDialog.Builder(activity).setTitle("Lưu lớp phủ").setView(name)
            .setPositiveButton("Lưu", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) {
                    String n = name.getText().toString().trim();
                    if (n.length() == 0 || n.equals("_last")) n = "Bộ " + (names().length + 1);
                    saved.edit().putString(n, snapshot()).apply();
                    toast("Đã lưu " + n);
                }
            }).setNegativeButton("Hủy", null).show();
    }

    public void open() {
        final String[] names = names();
        if (names.length == 0) { toast("Chưa có bộ nào được lưu"); return; }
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

    private void edit(final Box box) {
        LinearLayout v = new LinearLayout(activity);
        v.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * d);
        v.setPadding(pad, pad, pad, 0);

        TextView label = new TextView(activity);
        label.setText("Độ đậm (kéo trái để trong suốt hơn)");
        v.addView(label);
        SeekBar bar = new SeekBar(activity);
        bar.setMax(95);
        bar.setProgress(box.opacity - 5);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { box.opacity = p + 5; box.invalidate(); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        v.addView(bar);

        LinearLayout colors = new LinearLayout(activity);
        for (final int c : new int[]{0xFF14161A, 0xFFFFFFFF, 0xFF9E9E9E, 0xFFD32F2F, 0xFF388E3C, 0xFF1976D2, 0xFFFBC02D}) {
            View dot = new View(activity);
            dot.setBackgroundColor(c);
            dot.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { box.color = c; box.setImage(""); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (36 * d), 1);
            lp.setMargins(4, pad, 4, pad);
            colors.addView(dot, lp);
        }
        v.addView(colors);

        new AlertDialog.Builder(activity).setTitle("Tùy chỉnh lớp phủ").setView(v)
            .setPositiveButton("Xong", null)
            .setNeutralButton("Chọn ảnh", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) { picking = box; pickImage.run(); }
            }).show();
    }

    private class Box extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int color, opacity;
        String image = "";
        private Bitmap bitmap;
        private float lastX, lastY;
        private boolean resizing;

        Box(Context c) { super(c); }

        void setImage(String name) {
            image = name;
            bitmap = null;
            if (name.length() > 0) {
                String path = activity.getFileStreamPath(name).getPath();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(path, o);
                o.inSampleSize = 1;
                while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 2048) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                bitmap = BitmapFactory.decodeFile(path, o);
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int a = opacity * 255 / 100;
            if (bitmap != null) {
                p.setAlpha(a);
                c.drawBitmap(bitmap, null, new Rect(0, 0, getWidth(), getHeight()), p);
            } else {
                p.setColor(color);
                p.setAlpha(a);
                c.drawRect(0, 0, getWidth(), getHeight(), p);
            }
            if (locked) return;
            p.setColor(0xCC000000);
            c.drawRect(0, 0, 36 * d, 32 * d, p);
            c.drawRect(getWidth() - 36 * d, 0, getWidth(), 32 * d, p);
            c.drawRect(getWidth() - 36 * d, getHeight() - 32 * d, getWidth(), getHeight(), p);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(20 * d);
            c.drawText("⚙", 8 * d, 23 * d, p);
            c.drawText("×", getWidth() - 24 * d, 23 * d, p);
            c.drawText("◢", getWidth() - 26 * d, getHeight() - 9 * d, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (locked) return false;   // chạm đi thẳng xuống trang web
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                boolean top = e.getY() < 40 * d;
                if (top && e.getX() > getWidth() - 40 * d) { layer.removeView(this); return true; }
                if (top && e.getX() < 40 * d) { edit(this); return true; }
                resizing = e.getX() > getWidth() - 48 * d && e.getY() > getHeight() - 48 * d;
                bringToFront();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - lastX, dy = e.getRawY() - lastY;
                if (resizing) {
                    ViewGroup.LayoutParams lp = getLayoutParams();
                    lp.width = Math.max((int) (80 * d), lp.width + (int) dx);
                    lp.height = Math.max((int) (70 * d), lp.height + (int) dy);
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
