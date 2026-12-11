package org.pocketradio.widget;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;

public final class SettingsActivity extends Activity {
    static final String[] NAMES={"音乐","晨间","故事","播客"}, LETTERS={"M","N","S","R"};
    private final EditText[][] fields=new EditText[4][3];
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(0xfffaf3e8);
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(20),dp(16),dp(20),dp(30));
        scroll.addView(form);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30) scroll.setOnApplyWindowInsetsListener((v,i)->{
            var bars=i.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return i;});
        label(form,"Pocket Radio",30);label(form,"配置四个旋钮。音源留空时会播放内置铃音。",16);
        var p=getSharedPreferences("radio",0);
        for(int i=0;i<4;i++){
            final int slot=i;
            label(form,"旋钮 "+(i+1),20);
            String[] hints={"频道名称","旋钮字母或符号","HTTPS 节目单地址"};
            String[] values={p.getString("name"+i,NAMES[i]),p.getString("letter"+i,LETTERS[i]),p.getString("feed"+i,"")};
            for(int j=0;j<3;j++){
                EditText e=new EditText(this); e.setSingleLine();e.setHint(hints[j]);e.setContentDescription(hints[j]+" "+(i+1));
                if(j==2)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
                e.setText(values[j]); form.addView(e);fields[i][j]=e;
            }
            button(form,"试听此频道",()->{if(save())startForegroundService(Playback.command(this,"dial"+slot));});
        }
        button(form,"保存频道",()->{if(save())Toast.makeText(this,"频道已保存",Toast.LENGTH_SHORT).show();});
        button(form,"添加到桌面",()->{
            AppWidgetManager m=getSystemService(AppWidgetManager.class);
            if(!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this,RadioWidget.class),null,null))
                Toast.makeText(this,"请长按桌面空白处，在小组件中选择 Pocket Radio",Toast.LENGTH_LONG).show();
        });
    }
    private void button(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setOnClickListener(v->action.run());parent.addView(b);
    }
    private void label(LinearLayout p,String value,int size){
        TextView v=new TextView(this);v.setText(value);v.setTextColor(Color.rgb(67,46,32));v.setTextSize(size);v.setPadding(0,dp(12),0,dp(5));p.addView(v);
    }
    private boolean save(){
        var edit=getSharedPreferences("radio",0).edit();
        for(int i=0;i<4;i++){
            String n=fields[i][0].getText().toString().trim(), l=fields[i][1].getText().toString().trim(), f=fields[i][2].getText().toString().trim();
            if(n.isEmpty() || l.codePointCount(0,l.length())!=1 || (!f.isEmpty()&&!Feed.https(f))){
                EditText e=fields[i][n.isEmpty()?0:l.codePointCount(0,l.length())!=1?1:2];
                e.setError("请填写频道名称、一个字母或符号，以及有效的 HTTPS 地址（可留空）");e.requestFocus();return false;
            }
            edit.putString("name"+i,n).putString("letter"+i,l).putString("feed"+i,f);
        }
        edit.apply();RadioWidget.refresh(this);return true;
    }
}
