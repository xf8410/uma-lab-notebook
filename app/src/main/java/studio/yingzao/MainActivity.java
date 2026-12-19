package studio.yingzao;
import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
 private final ArrayList<Uri> photos=new ArrayList<>();
 private Uri audio,output;
 private LinearLayout body;
 private TextView status;
 private EditText lyrics;
 private Button images,sound,render,play,stop;
 private SeekBar seconds;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile Thread active;
 private boolean busy;
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private void add(View v,int space){
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.topMargin=dp(space);body.addView(v,p);
 }
 private TextView label(String title,int size,int color){
  TextView v=new TextView(this);v.setText(title);v.setTextSize(size);v.setTextColor(color);add(v,14);return v;
 }
 private Button button(String text,boolean primary,View.OnClickListener action){
  Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(16);
  b.setTextColor(primary?0xff08261f:0xffe6f4f3);
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(15));bg.setColor(primary?0xff7ee8be:0xff203038);
  b.setBackground(bg);b.setMinHeight(dp(54));b.setOnClickListener(action);add(b,10);return b;
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  ScrollView page=new ScrollView(this); page.setBackgroundColor(0xff0c151b);
  body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);page.addView(body);
  page.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  body.setPadding(dp(22),dp(12),dp(22),dp(36));setContentView(page);
  label("YINGZAO   /   01      ·      本机离线",13,0xff7ee8be);
  label("映造  /  照片成片",28,0xfff5f8fa);
  label("9:16   ·   540 × 960   ·   24 帧/秒   ·   自动推拉",14,0xffb4c6cf);
  images=button("＋  选择 1–12 张照片",false,v->pick(1));
  sound=button("＋  配乐  ·  M4A / AAC 音轨",false,v->{if(audio==null)pick(2);else{audio=null;refresh();}});
  label("字幕  /  每行最多 24 字，按全片时长均分",14,0xffb4c6cf);
  lyrics=new EditText(this);lyrics.setHint("粘贴歌词，或留空");lyrics.setMinLines(2);lyrics.setMaxLines(5);lyrics.setGravity(Gravity.TOP);lyrics.setTextSize(16);lyrics.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2500)});add(lyrics,8);
  status=label("",15,0xff7ee8be);seconds=new SeekBar(this);seconds.setMax(4);seconds.setProgress(2);add(seconds,12);
  seconds.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int n,boolean user){refresh();}
   public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
  });
  render=button("导出 MP4",true,v->start());
  stop=button("取消导出",false,v->{Thread t=active;if(t!=null)t.interrupt();});
  play=button("播放刚才的成片",false,v->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(output,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(ActivityNotFoundException ex){status.setText("请在相册中查看");}});
  label("照片居中裁切。长音乐截尾，短音乐结束后静音。导出时请保持前台。",13,0xffa4b7c1);
  if(state!=null){
   ArrayList<Uri> list=state.getParcelableArrayList("images");if(list!=null)photos.addAll(list);
   audio=state.getParcelable("audio");output=state.getParcelable("output");lyrics.setText(state.getString("text"));seconds.setProgress(state.getInt("duration",2));
  }
  refresh();lock(false);
 }
 private void refresh(){
  images.setText(photos.isEmpty()?"＋  选择 1–12 张照片":"已选 "+photos.size()+" 张  ·  重新选择");
  sound.setText(audio==null?"＋  配乐  ·  M4A / AAC 音轨":"已选配乐  ·  点击移除");
  int s=seconds.getProgress()+1;status.setText("每张 "+s+" 秒     /     总计 "+s*photos.size()+" 秒");
 }
 private void pick(int code){
  Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(code==1?"image/*":"audio/*");
  i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,code==1);startActivityForResult(i,code);
 }
 @Override protected void onActivityResult(int code,int result,Intent i){
  super.onActivityResult(code,result,i);if(result!=RESULT_OK||i==null||busy)return;
  if(code==1){
   ClipData clip=i.getClipData();ArrayList<Uri> selected=new ArrayList<>();
   if(clip!=null){if(clip.getItemCount()>Timeline.MAX_IMAGES){status.setText("请最多选择 12 张");return;}
    for(int k=0;k<clip.getItemCount();k++)selected.add(clip.getItemAt(k).getUri());}
   else if(i.getData()!=null)selected.add(i.getData());
   if(!selected.isEmpty()){photos.clear();photos.addAll(selected);}
  }else if(code==2)audio=i.getData();refresh();
 }
 private void lock(boolean value){
  busy=value;for(View v:new View[]{images,sound,seconds,lyrics,render}){v.setEnabled(!value);v.setAlpha(value?.55f:1f);}
  stop.setVisibility(value?View.VISIBLE:View.GONE);play.setVisibility(!value&&output!=null?View.VISIBLE:View.GONE);
  body.setKeepScreenOn(value);
 }
 private void start(){
  if(busy)return;if(photos.isEmpty()){status.setText("先选照片");return;}
  ArrayList<Uri> list=new ArrayList<>(photos);Uri music=audio;String text=lyrics.getText().toString();int sec=seconds.getProgress()+1;
  lock(true);status.setText("准备素材…");
  worker.execute(()->{
   active=Thread.currentThread();
   try{
    Uri uri=new Movie(getContentResolver(),list,music,text,sec).save(p->runOnUiThread(()->status.setText("编码中  "+p+"%")));
    runOnUiThread(()->{output=uri;status.setText("已保存到相册 · Movies/Yingzao");});
   }catch(Exception e){String msg=e instanceof InterruptedException?"已取消":"导出失败 · "+e.getMessage();runOnUiThread(()->status.setText(msg));}
   finally{active=null;runOnUiThread(()->lock(false));}
  });
 }
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putParcelableArrayList("images",photos);b.putParcelable("audio",audio);b.putParcelable("output",output);b.putString("text",lyrics.getText().toString());b.putInt("duration",seconds.getProgress());}
 @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}