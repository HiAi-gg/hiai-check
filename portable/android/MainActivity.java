package gg.hiai.check;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.widget.Button;
import android.util.Log;
import java.io.*;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class MainActivity extends Activity {
 private WebView web;
 private FrameLayout root;
 private boolean recovered;
 private LocalFiles bridge;
 private ValueCallback<Uri[]> pending;
 private final ArrayList<Uri> incoming=new ArrayList<>();
 private File target;
 private OutputStream output;
 private void message(String text){
  runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());
 }
 private boolean valid(Uri u){
  if(u==null||!"content".equals(u.getScheme()))return false;
  String type=getContentResolver().getType(u);
  return type!=null && (type.startsWith("image/")||type.startsWith("video/")||type.equals("application/zip")||type.equals("application/json"));
 }
 private void finishPicker(Uri[] files){
  ValueCallback<Uri[]> callback=pending;pending=null;
  if(callback!=null)callback.onReceiveValue(files);
 }
 private final class LocalFiles {
  private volatile boolean closed;
  private void evaluate(String script){
   runOnUiThread(()->{
    if(!closed && bridge==this && web!=null)web.evaluateJavascript(script,null);
   });
  }
  synchronized void release(){
   closed=true;
   // An already opened system save dialog owns its completed file until onActivityResult.
   if(output!=null){
    try{output.close();}catch(IOException ignored){}
    output=null;
    if(target!=null)target.delete();
    target=null;
   }
  }
  @JavascriptInterface public void ready(){
   if(incoming.isEmpty())return;
   new Thread(()->{
    try{
     long total=0;
     byte[] block=new byte[49152];
     for(Uri uri:incoming){
      if(!valid(uri))throw new IOException();
      String type=getContentResolver().getType(uri);
      try(InputStream in=getContentResolver().openInputStream(uri)){
       int n;
       while(!closed && (n=in.read(block))!=-1){
        total+=n;
        if(total>128L*1024*1024)throw new IOException();
        String piece=Base64.encodeToString(block,0,n,Base64.NO_WRAP);
        evaluate("window.shareChunk('"+piece+"')");
       }
       evaluate("window.shareFile("+JSONObject.quote(type)+")");
      }
     }
     runOnUiThread(()->{if(!closed)incoming.clear();});
     evaluate("window.shareDone()");
    }catch(Exception e){message("Cannot read shared media. Choose local files instead (Share limit 128 MiB).");}
   }).start();
  }
  @JavascriptInterface public synchronized void begin(String name)throws IOException{
   if(closed||target!=null)throw new IOException();
   target=File.createTempFile("out", ".tmp",getCacheDir());
   output=new BufferedOutputStream(new FileOutputStream(target));
   exportName=name.replaceAll("[^a-zA-Z0-9._-]","_");
  }
  @JavascriptInterface public synchronized void write(String chunk)throws IOException{
   if(output==null)throw new IOException();
   output.write(Base64.decode(chunk,Base64.NO_WRAP));
  }
  @JavascriptInterface public synchronized void finish()throws IOException{
   if(closed||output==null)throw new IOException();
   output.close();output=null;
   runOnUiThread(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
     .setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE)
     .putExtra(Intent.EXTRA_TITLE,exportName),72));
  }
 }
 private String exportName;
 @Override protected void onCreate(Bundle saved){
  super.onCreate(saved);
  Intent intent=getIntent();
  if(saved==null){
   if(Intent.ACTION_SEND.equals(intent.getAction())){
    Uri u=intent.getParcelableExtra(Intent.EXTRA_STREAM);
    if(u!=null)incoming.add(u);
   }else if(Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())){
    ArrayList<Uri> list=intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
    if(list!=null&&list.size()<=100)incoming.addAll(list);
   }
  }
  root=new FrameLayout(this);
  root.setBackgroundColor(0xff101418);
  root.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
   return i.consumeSystemWindowInsets();
  });
  setContentView(root);
  openReview();
 }
 private void releaseReview(){
  if(web==null)return;
  WebView old=web;
  web=null;
  pending=null;
  if(bridge!=null)bridge.release();
  bridge=null;
  root.removeView(old);
  old.destroy();
 }
 private void retryScreen(){
  Button retry=new Button(this);
  retry.setText("WebView stopped. Tap to reopen HiAi-Check");
  retry.setOnClickListener(v->{root.removeView(v);recovered=false;openReview();});
  root.addView(retry);
 }
 private void openReview(){
  if(isFinishing()||isDestroyed())return;
  try{
   web=new WebView(this);
  }catch(RuntimeException unavailable){
   retryScreen();return;
  }
  web.setBackgroundColor(0xff101418);
  root.addView(web);
  WebSettings prefs=web.getSettings();
  prefs.setJavaScriptEnabled(true);prefs.setDomStorageEnabled(true);
  prefs.setAllowFileAccess(false);prefs.setAllowContentAccess(true);prefs.setBlockNetworkLoads(true);
  bridge=new LocalFiles();
  web.addJavascriptInterface(bridge,"CheckAndroid");
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
    if(web!=view)return true;
    Log.w("HiAi-Check","WebView renderer lost, crashed="+detail.didCrash());
    releaseReview();
    if(!recovered){
     recovered=true;
     root.post(MainActivity.this::openReview);
    }else retryScreen();
    return true;
   }
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
  });
  web.setWebChromeClient(new WebChromeClient(){
   @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams params){
    finishPicker(null);pending=cb;
    try{
     startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
       .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"video/*","image/*","application/zip","application/json"})
       .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,params.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE)
       .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),71);
    }catch(RuntimeException e){finishPicker(null);}
    return true;
   }
  });
  try(InputStream input=getAssets().open("index.html"); ByteArrayOutputStream buf=new ByteArrayOutputStream()){
   byte[] chunk=new byte[8192];int n;
   while((n=input.read(chunk))!=-1)buf.write(chunk,0,n);
   web.loadDataWithBaseURL("https://appassets.androidplatform.net/",buf.toString(StandardCharsets.UTF_8.name()),"text/html","UTF-8",null);
  }catch(IOException e){finish();}
 }
 @Override protected void onActivityResult(int request,int status,Intent data){
  super.onActivityResult(request,status,data);
  if(request==72&&target!=null){
   File temp=target;target=null;
   new Thread(()->{
    try{
     if(status==RESULT_OK&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme())){
      try(InputStream in=new FileInputStream(temp);OutputStream out=getContentResolver().openOutputStream(data.getData())){
       byte[] block=new byte[65536];int n;
       while((n=in.read(block))!=-1)out.write(block,0,n);
      }
      message("Saved");
     }
    }catch(Exception e){message("Cannot save this file");}finally{temp.delete();}
   }).start();return;
  }
  if(request!=71)return;
  try{
   ArrayList<Uri> files=new ArrayList<>();
   if(status==RESULT_OK&&data!=null){
    if(data.getClipData()!=null){
     for(int i=0;i<data.getClipData().getItemCount();i++){
      Uri u=data.getClipData().getItemAt(i).getUri();if(valid(u))files.add(u);
     }
    }else if(valid(data.getData()))files.add(data.getData());
   }
   finishPicker(files.isEmpty()?null:files.toArray(new Uri[0]));
  }catch(RuntimeException e){finishPicker(null);}
 }
 @Override protected void onDestroy(){
  finishPicker(null);releaseReview();
  try{if(output!=null)output.close();}catch(IOException ignored){}
  if(target!=null)target.delete();
  super.onDestroy();
 }
}
