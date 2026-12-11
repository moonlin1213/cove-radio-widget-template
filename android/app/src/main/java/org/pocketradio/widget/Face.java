package org.pocketradio.widget;

import android.content.*;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import java.io.*;

final class Face {
    private static Bitmap wood;
    private static Typeface pixel;
    private static final int INK=0xff483624;
    static Bitmap draw(Context c,SharedPreferences p,int slot,boolean lit){
        if(wood==null){
            try(InputStream in=c.getAssets().open("cove-radio-medium.webp")){wood=BitmapFactory.decodeStream(in);}
            catch(IOException e){throw new IllegalStateException("Missing radio artwork",e);}
            pixel=Typeface.createFromAsset(c.getAssets(),"FusionPixel.otf");
        }
        Bitmap image=Bitmap.createBitmap(640,292,Bitmap.Config.ARGB_8888);
        Canvas g=new Canvas(image);g.scale(640f/798,292f/363);g.translate(-12,-21);
        Paint b=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        g.drawBitmap(wood,null,new Rect(0,0,822,389),b);
        RectF lcd=new RectF(299,83,755,219);
        Path glass=new Path();glass.addRoundRect(lcd,17,17,Path.Direction.CW);g.save();g.clipPath(glass);
        g.drawColor(lit?0xffebba6d:0xffbfbaa5);
        if(lit){b.setShader(new RadialGradient(527,233,235,0xffffe1a6,0x00ffe1a6,Shader.TileMode.CLAMP));
            g.drawRect(lcd,b);b.setShader(null);}
        b.setColor(0x26493724);
        for(int y=84;y<220;y+=4)for(int x=300;x<756;x+=4)g.drawCircle(x,y,0.8f,b);
        g.restore();
        TextPaint t=new TextPaint(Paint.ANTI_ALIAS_FLAG);t.setTypeface(pixel);t.setColor(INK);t.setTextSize(21);
        line(g,t,p.getString("name"+slot,SettingsActivity.NAMES[slot]),310,124,425);
        t.setTextSize(31);line(g,t,p.getString("title","选择频道"),310,173,263);
        for(int j=0;j<3;j++){
            float x=611+j*55;
            b.setColor((j==0&&!p.getBoolean("back",false))||(j==2&&!p.getBoolean("next",false))?0x55483624:INK);
            if(j==1&&lit){g.drawRect(x-8,147,x-3,169,b);g.drawRect(x+3,147,x+8,169,b);}
            else {float s=j==0?-1:1, r=j==1?12:9;
                Path tri=new Path();tri.moveTo(x-r*s,157-r);tri.lineTo(x+r*s,157);tri.lineTo(x-r*s,157+r);tri.close();g.drawPath(tri,b);}
        }
        for(int i=0;i<4;i++){
            float x=353+i*116.5f,y=280;
            if(lit && slot==i){
                for(int n=6;n>=1;n--){b.setStyle(Paint.Style.STROKE);b.setStrokeWidth(n*2);b.setColor(n==1?0xffffe4a0:0x18ffb840);g.drawCircle(x,y,35,b);}
                b.setStyle(Paint.Style.FILL);
            }
            String letter=p.getString("letter"+i,SettingsActivity.LETTERS[i]);
            if(!SettingsActivity.LETTERS[i].equals(letter)){
                b.setColor(0xfff4d9a8);g.drawCircle(x,y,24,b);
                t.setTypeface(Typeface.create("serif",Typeface.ITALIC));t.setTextSize(24);
                g.drawText(letter,x-t.measureText(letter)/2,y-(t.descent()+t.ascent())/2,t);
            }
        }
        return image;
    }
    private static void line(Canvas g,TextPaint p,String text,float x,float y,int max){
        g.drawText(TextUtils.ellipsize(text,p,max,TextUtils.TruncateAt.END).toString(),x,y,p);
    }
}
