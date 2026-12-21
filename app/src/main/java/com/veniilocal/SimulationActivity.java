package com.veniilocal;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Standalone demo. No robot client, map store or command queue. */
public final class SimulationActivity extends Activity {
    private static final int INK=0xff153431, GREEN=0xff006957, WHITE=0xffffffff;
    private static final String[] ROOMS={"Salon","Cuisine","Chambre"};
    private final ArrayList<PointF> path=new ArrayList<>();
    private int mask=7, speed=1, end;
    private float cursor, peak;
    private boolean running, returning, done;
    private Plan plan;
    private TextView status, stats;
    private Button play, dock;
    private final CheckBox[] boxes=new CheckBox[3];

    private int dp(int n){ return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView label(String s,int size,int color){
        TextView t=new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0,dp(6),0,dp(6));
        return t;
    }
    private Button button(String s, boolean primary){
        Button b=new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(primary?WHITE:GREEN);
        GradientDrawable shape=new GradientDrawable();
        shape.setCornerRadius(dp(15)); shape.setColor(primary?GREEN:0xffdef1eb);
        b.setBackground(shape); b.setPadding(dp(8),dp(10),dp(8),dp(10));
        b.setMinHeight(dp(50));
        return b;
    }
    private void cell(LinearLayout row, View view){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
        p.setMargins(dp(2),dp(5),dp(2),dp(5));
        row.addView(view,p);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){
            mask=state.getInt("rooms",7); speed=state.getInt("speed",1);
            peak=state.getFloat("peak"); cursor=state.getFloat("progress"); returning=state.getBoolean("home");
            done=state.getBoolean("done");
        }
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xfff4f8f7);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16),dp(30),dp(16),dp(36));
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v,w)->{
            v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),
                    w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom()); return w;
        });
        setContentView(scroll);
        TextView title=label("Simulation hors ligne",25,INK);
        title.setTypeface(Typeface.DEFAULT_BOLD); root.addView(title);
        root.addView(label("Plan et batterie fictifs. Aucune commande envoyée au robot.",14,GREEN));
        status=label("",19,INK); root.addView(status);
        plan=new Plan(this); root.addView(plan,-1,-2);
        stats=label("",15,INK); root.addView(stats);
        root.addView(label("Pièces à nettoyer",15,GREEN));
        LinearLayout choices=new LinearLayout(this); root.addView(choices);
        for(int i=0;i<3;i++){
            final int bit=1<<i;
            CheckBox box=boxes[i]=new CheckBox(this);
            box.setText(ROOMS[i]); box.setTextSize(12); box.setTextColor(INK);
            box.setChecked((mask&bit)!=0);
            box.setOnClickListener(v->{
                mask^=bit;
                if(mask==0){
                    mask=bit; box.setChecked(true);
                    Toast.makeText(this,"Sélectionne au moins une pièce",Toast.LENGTH_SHORT).show();
                }
                reset();
            });
            cell(choices,box);
        }
        LinearLayout actions=new LinearLayout(this); root.addView(actions);
        play=button("",true); dock=button("Retour à la base",false);
        cell(actions,play); cell(actions,dock);
        play.setOnClickListener(v->{
            if(done) reset();
            run(!running);
        });
        dock.setOnClickListener(v->{
            returning=true; run(true);
        });
        LinearLayout options=new LinearLayout(this); root.addView(options);
        Button fast=button("Vitesse ×"+speed,false), clear=button("Réinitialiser",false);
        cell(options,fast); cell(options,clear);
        fast.setOnClickListener(v->{speed=speed==1?4:1; fast.setText("Vitesse ×"+speed);});
        clear.setOnClickListener(v->reset());
        Button close=button("Quitter la simulation",false);
        root.addView(close,-1,-2); close.setOnClickListener(v->finish());
        buildPath(); refresh();
    }

    // Uniformly spaced steps keep speed constant across turns.
    private void line(float x,float y){
        PointF a=path.get(path.size()-1);
        int count=(int)Math.ceil(Math.hypot(x-a.x,y-a.y));
        for(int j=1;j<=count;j++) path.add(new PointF(a.x+(x-a.x)*j/count,a.y+(y-a.y)*j/count));
    }
    private void buildPath(){
        path.clear(); path.add(new PointF(16,184));
        for(int i=0;i<3;i++) if((mask&(1<<i))!=0){
            int mid=50+100*i;
            line(mid,184); line(mid,144); line(mid-35,144);
            for(int j=0;j<8;j++){
                int y=144-j*15;
                line(mid+(j%2==0?35:-35),y);
                if(j<7) line(mid+(j%2==0?35:-35),y-15);
            }
            line(mid,39); line(mid,184);
        }
        end=path.size()-1;
        line(16,184);
    }
    private void reset(){
        running=returning=done=false; cursor=peak=0;
        plan.removeCallbacks(tick); buildPath(); refresh();
    }
    private void run(boolean active){
        running=active; plan.removeCallbacks(tick);
        if(active) plan.postDelayed(tick,40);
        refresh();
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!running) return;
            cursor+= (returning?-1:1)*speed;
            if(cursor<=0 || cursor>=path.size()-1){
                cursor=returning?0:path.size()-1;
                running=false; done=true;
            }
            refresh();
            if(running) plan.postDelayed(this,40);
        }
    };
    private void refresh(){
        peak=Math.max(cursor,peak);
        int progress=Math.min(100,(int)(100*peak/end));
        boolean back=returning||cursor>=end;
        status.setText(done?(returning?"De retour à la base":"Nettoyage terminé"):
            running?(back?"Retour à la base":"Nettoyage en cours"):cursor==0?"Prêt à démarrer":"En pause");
        stats.setText("Parcours  "+progress+" %     •     Batterie  "+(100-progress/4)+" %");
        play.setText(done?"Rejouer":running?"Pause":cursor==0?"Démarrer":"Reprendre");
        boolean allow=cursor>0&&!back&&!done;
        dock.setEnabled(allow); dock.setAlpha(allow?1f:0.45f);
        for(CheckBox box:boxes) box.setEnabled(done||(!running&&cursor==0));
        plan.invalidate();
    }
    @Override protected void onPause(){ run(false); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putFloat("peak",peak); b.putInt("rooms",mask); b.putInt("speed",speed); b.putFloat("progress",cursor);
        b.putBoolean("home",returning); b.putBoolean("done",done);
        super.onSaveInstanceState(b);
    }
    private final class Plan extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Plan(Context c){super(c);setContentDescription("Plan virtuel de trois pièces avec base en bas à gauche");}
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w); setMeasuredDimension(width,width*2/3);
        }
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/300f,getHeight()/200f);
            p.setStyle(Paint.Style.FILL); p.setColor(WHITE);
            c.drawRoundRect(0,0,300,200,10,10,p);
            p.setTextSize(11); p.setTextAlign(Paint.Align.CENTER); p.setStrokeWidth(3);
            for(int i=0;i<3;i++){
                int m=50+i*100;
                p.setColor((mask&(1<<i))!=0?0xffdcf3ed:0xffeaedef);
                c.drawRect(m-47,4,m+47,160,p);
                p.setColor(INK); c.drawText(ROOMS[i],m,22,p);
                c.drawLine(m-48,4,m-48,160,p); c.drawLine(m+48,4,m+48,160,p);
                c.drawLine(m-48,160,m-14,160,p); c.drawLine(m+14,160,m+48,160,p);
            }
            p.setColor(GREEN);c.drawRoundRect(5,172,27,197,4,4,p);
            p.setColor(INK); c.drawText("Base",48,178,p);
            Path trail=new Path(); trail.moveTo(16,184);
            for(int i=1;i<=(int)peak;i++){
                PointF a=path.get(i); trail.lineTo(a.x,a.y);
            }
            p.setColor(0xff24a785); p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2); c.drawPath(trail,p);
            PointF r=path.get((int)cursor);
            p.setStyle(Paint.Style.FILL); p.setColor(INK); c.drawCircle(r.x,r.y,10,p);
            p.setColor(WHITE); c.drawCircle(r.x,r.y,8,p);
            p.setColor(GREEN); c.drawCircle(r.x,r.y-2,3,p);
        }
    }
}