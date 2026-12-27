package th.cameraguide;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraState;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.LiveData;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public class MainActivity extends ComponentActivity {
 // เจ้าของจะใส่เสียงที่อัดเองที่ app/src/main/assets/myvoice/
 // left.wav = ซ้าย; right.wav = ขวา; up.wav = ขึ้น; down.wav = ลง (ตำแหน่งใบหน้าในภาพ)
 // center.wav = "หยุดยิ้ม" (ให้เจ้าของอัดคำนี้เอง); shutter.wav = เสียงชัตเตอร์หลังบันทึกสำเร็จ
 // ลอง .wav ก่อน ถ้าเปิดไม่ได้จึงลอง .mp3 ชื่อเดียวกัน; ถ้าทั้งคู่ไม่มี ให้ข้ามเสียง
 // เตรียมล่วงหน้าหนึ่งตัวเล่นต่อไฟล์ ไม่วนอัตโนมัติ ไม่ตั้งเวลาเริ่มเสียง
 // ทิศต่างกันเล่นพร้อมกันได้ แต่ทิศเดียวกันเริ่มซ้ำได้เมื่อจบและได้ผลจากเฟรมใหม่เท่านั้น
 static final class MyVoice {
  static final String[] KEYS={"left","right","up","down","center","shutter"};
  static final long MAX_PREPARE_MS=3000;
  static final class Slot {
   MediaPlayer player;
   boolean ready,playing,seeking;
   long createdAt;
   Runnable done;
  }
  final Map<String,Slot> slots=new HashMap<>();
  static AssetFileDescriptor openVoiceAsset(Context context,String key) throws IOException {
   String path="myvoice/"+key;
   try{return context.getAssets().openFd(path+".wav");}
   catch(IOException noWav){return context.getAssets().openFd(path+".mp3");}
  }
  MyVoice(Context context){
   AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
   for(String key:KEYS){
    Slot slot=new Slot();slots.put(key,slot);
    try(AssetFileDescriptor fd=openVoiceAsset(context,key)){
     MediaPlayer player=new MediaPlayer();slot.player=player;slot.createdAt=SystemClock.elapsedRealtime();
     player.setAudioAttributes(attrs);
     player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
     player.setOnPreparedListener(it->{if(slot.player==it)slot.ready=true;}); // ไม่สั่งเล่นจาก callback นี้
     player.setOnSeekCompleteListener(it->{if(slot.player==it)slot.seeking=false;});
     player.setOnCompletionListener(it->{if(slot.player==it&&slot.playing){slot.playing=false;complete(slot);}});
     player.setOnErrorListener((it,w,e)->{if(slot.player==it){Runnable done=slot.done;release(slot);if(done!=null)done.run();}return true;});
     player.prepareAsync();
    }catch(IOException|RuntimeException e){release(slot);}
   }
  }
  static void complete(Slot slot){Runnable done=slot.done;slot.done=null;if(done!=null)done.run();}
  static void release(Slot slot){
   MediaPlayer p=slot.player;slot.player=null;slot.ready=slot.playing=slot.seeking=false;slot.done=null;
   if(p!=null)p.release();
  }
  // เรียกได้เฉพาะจากผลเฟรมที่ผ่านเงื่อนไข หรือจากเหตุการณ์ถ่ายสำเร็จสำหรับ shutter
  boolean playFromEvent(String key,Runnable done){
   Slot slot=slots.get(key);
   if(slot!=null&&slot.player!=null&&!slot.ready&&
      SystemClock.elapsedRealtime()-slot.createdAt>=MAX_PREPARE_MS)release(slot);
   if(slot==null||slot.player==null){if(done!=null)done.run();return true;}
   if(!slot.ready||slot.playing||slot.seeking)return false;
   slot.done=done;slot.playing=true;
   try{slot.player.start();return true;}
   catch(RuntimeException e){release(slot);if(done!=null)done.run();return true;}
  }
  void playDirection(String key){playFromEvent(key,null);}
  void stopKey(String key){
   Slot slot=slots.get(key);if(slot==null)return;
   slot.done=null;
   if(slot.player!=null&&slot.playing){
    slot.playing=false;
    try{slot.player.pause();slot.seeking=true;slot.player.seekTo(0);}
    catch(RuntimeException e){release(slot);}
   }
  }
  void stopDirections(){for(String key:new String[]{"left","right","up","down"})stopKey(key);}
  void stop(){for(String key:KEYS)stopKey(key);}
  void close(){for(Slot slot:slots.values())release(slot);}
 }
 final ExecutorService analysisWorker=Executors.newSingleThreadExecutor();
 volatile long analysisToken=-1, foregroundEpoch;
 final AtomicLong frameSequence=new AtomicLong();
 long lastDeliveredFrame;
 static final Executor INLINE_RESULT=Runnable::run;
 Executor main;
 long center=-1;
 MyVoice myVoice;
 boolean centerCueStarted,wasCentered;
 TextView detectorStatus;
 long detectedFrames;
 ImageAnalysis activeAnalysis;
 static final long MAX_FRAME_AGE_MS=1200;
 static final String TAG="CameraGuide";
 ActivityResultLauncher<String> cameraPermission;
 boolean opening,permissionInFlight;
 LiveData<CameraState> observedCamera;
 ProcessCameraProvider provider; PreviewView preview; ImageCapture camera;
 FaceDetector guide; LinearLayout panel; TextView status;
 boolean front=true,busy,closed,waitingForNext;
 long session;
 @Override public void onCreate(Bundle b){super.onCreate(b);main=ContextCompat.getMainExecutor(this);myVoice=new MyVoice(this);
  guide=FaceDetection.getClient(new FaceDetectorOptions.Builder()
    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
    // ขอให้มองหาใบหน้ากว้างราว 8% ของเฟรม จากค่าเริ่มต้น 10%; ไม่รับประกันระยะจริง
    .setMinFaceSize(0.08f)
    .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
    .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
    .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE).build());
  if(b!=null){front=b.getBoolean("useFront",true);waitingForNext=b.getBoolean("waitingForNext",false);}
  cameraPermission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),granted->{
   permissionInFlight=false;
   if(granted)preview.post(()->{if(cameraForeground()&&!busy&&camera==null&&!opening)startCamera();});
   else showPermissionHelp();
  });
  cameraUI();
  if(!hasCameraPermission()&&!getPreferences(MODE_PRIVATE).getBoolean("cameraPermissionAsked",false))
   preview.post(()->{if(!closed)requestOrOpenCamera();});
 }
 @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("useFront",front);out.putBoolean("waitingForNext",waitingForNext);super.onSaveInstanceState(out);}
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 void screen(String title){ScrollView scroll=new ScrollView(this);panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(16),dp(16),dp(16));scroll.addView(panel);setContentView(scroll);
  ViewCompat.setOnApplyWindowInsetsListener(scroll,(v,w)->{Insets safe=w.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return w;});ViewCompat.requestApplyInsets(scroll);
  TextView heading=new TextView(this);heading.setText(title);heading.setTextSize(26);heading.setAccessibilityHeading(true);panel.addView(heading);
  status=new TextView(this);status.setTextSize(18);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);panel.addView(status);
 }
 Button button(String text){Button b=new Button(this);b.setMinHeight(dp(52));b.setAllCaps(false);b.setText(text);panel.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
 void cameraUI(){busy=false;wasCentered=centerCueStarted=false;myVoice.stop();
  screen("Tuk Camera");status.setText("กดเปิดกล้องเพื่อเริ่ม");
  detectorStatus=new TextView(this);detectorStatus.setTextSize(16);detectorStatus.setText("เฟรมตรวจจับ: 0");panel.addView(detectorStatus);preview=new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);panel.addView(preview,new LinearLayout.LayoutParams(-1,dp(250)));
  button("เปิดกล้อง / ลองใหม่").setOnClickListener(v->requestOrOpenCamera());
  button("ตั้งค่าสิทธิ์กล้อง").setOnClickListener(v->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null))));
  button("เลือกกล้องหน้า หรือกล้องหลัง").setOnClickListener(v->choose("เลือกกล้อง",new String[]{"กล้องหน้า","กล้องหลัง"},front?0:1,i->{if(busy)return;boolean f=i==0;if(provider!=null&&!available(f)){status.setText("ไม่พบกล้องที่เลือก");return;}front=f;if(hasCameraPermission()){if(provider!=null)bind(false);else startCamera();}else showPermissionHelp();}));
  button("ถ่ายภาพด้วยตนเอง").setOnClickListener(v->{if(camera==null)status.setText("โปรดเปิดกล้องก่อน");else capture();});
  button("เตรียมถ่ายรูปถัดไป").setOnClickListener(v->prepareNextPhoto());
  button("ฟังสถานะล่าสุด").setOnClickListener(v->{if(busy||centerCueStarted)return;status.announceForAccessibility(status.getText()+". "+detectorStatus.getText());});
 }
 boolean hasCameraPermission(){return ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
 void showPermissionHelp(){status.setText("ยังไม่ได้รับสิทธิ์ใช้กล้อง กดเปิดกล้องอีกครั้ง หรือกดตั้งค่าสิทธิ์กล้อง");}
 void requestOrOpenCamera(){
  if(closed||busy||permissionInFlight)return;
  if(hasCameraPermission()){startCamera();return;}
  getPreferences(MODE_PRIVATE).edit().putBoolean("cameraPermissionAsked",true).apply();
  permissionInFlight=true;cameraPermission.launch(Manifest.permission.CAMERA);
 }
 @Override protected void onStart(){
  super.onStart();if(activeAnalysis!=null&&!busy&&!waitingForNext)analysisToken=session;
 }
 @Override protected void onResume(){
  super.onResume();
  if(closed||busy)return;
  if(hasCameraPermission()){
   if(camera==null&&!opening){PreviewView view=preview;view.post(()->{if(preview==view&&cameraForeground()&&camera==null&&!opening&&!busy)startCamera();});}
  }else{
   if(camera!=null||opening){session++;opening=false;stopCameraSession();}
   if(!permissionInFlight&&getPreferences(MODE_PRIVATE).getBoolean("cameraPermissionAsked",false))showPermissionHelp();
  }
 }
 CameraSelector selector(boolean frontLens){return frontLens?CameraSelector.DEFAULT_FRONT_CAMERA:CameraSelector.DEFAULT_BACK_CAMERA;}
 boolean available(boolean frontLens){try{return provider!=null&&provider.hasCamera(selector(frontLens));}catch(Exception e){Log.w(TAG,"hasCamera",e);return false;}}
 int displayRotation(){return preview.getDisplay()==null?Surface.ROTATION_0:preview.getDisplay().getRotation();}
 void startCamera(){
  if(closed||busy||opening||!cameraForeground())return;
  if(!hasCameraPermission()){showPermissionHelp();return;}
  if(provider!=null){bind(false);return;}
  opening=true;status.setText("กำลังเปิดกล้อง");long token=++session;
  try{
   var future=ProcessCameraProvider.getInstance(this);
   future.addListener(()->{
    if(closed||token!=session)return;
    opening=false;
    try{
     provider=future.get();
     if(!hasCameraPermission()){showPermissionHelp();return;}
     bind(false);
    }catch(Exception e){Log.e(TAG,"Camera provider initialization",e);status.setText("เริ่มระบบกล้องไม่ได้ ลองกดเปิดกล้องอีกครั้ง");}
   },main);
  }catch(RuntimeException e){opening=false;Log.e(TAG,"Camera provider request",e);status.setText("เริ่มระบบกล้องไม่ได้");}
 }
 void stopCameraSession(){
  if(observedCamera!=null){observedCamera.removeObservers(this);observedCamera=null;}
  detachAnalysis();camera=null;
  if(provider!=null)provider.unbindAll();
 }
 void bind(boolean onlyManual){
  if(provider==null||closed||busy||!cameraForeground())return;
  if(!hasCameraPermission()){showPermissionHelp();return;}
  long token=++session;wasCentered=centerCueStarted=false;myVoice.stop();
  detectedFrames=0;detectorStatus.setText("เฟรมตรวจจับ: 0 — รอผลจากกล้อง");
  try{
   stopCameraSession();
   if(!available(front)){
    if(!available(!front)){status.setText("ไม่พบกล้องที่ใช้งานได้");return;}
    front=!front;
   }
   int rotation=displayRotation();
   Preview p=new Preview.Builder().setTargetRotation(rotation).build();p.setSurfaceProvider(preview.getSurfaceProvider());
   ImageCapture snap=new ImageCapture.Builder().setTargetRotation(rotation)
    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();
   androidx.camera.core.Camera bound;
   if(onlyManual){bound=provider.bindToLifecycle(this,selector(front),p,snap);}
   else{
    // 960x720 เพิ่มรายละเอียดหน้าไกลโดยไม่ขอความละเอียดสูงสุด; ถ้าไม่มีให้เลือกขนาดต่ำกว่าใกล้ที่สุดก่อน
    // ยังคง FAST วิเคราะห์นอกเธรดหน้าจอ และเก็บเฉพาะเฟรมล่าสุดเพื่อลดความหน่วง
    ResolutionSelector sizes=new ResolutionSelector.Builder().setResolutionStrategy(
     new ResolutionStrategy(new Size(960,720),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build();
    ImageAnalysis analysis=new ImageAnalysis.Builder().setTargetRotation(rotation).setResolutionSelector(sizes)
     .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
     .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
    activeAnalysis=analysis;attachAnalyzer(analysis,token);
    bound=provider.bindToLifecycle(this,selector(front),p,snap,analysis);
   }
   camera=snap;analysisToken=onlyManual||waitingForNext?-1:token;
   String lens=front?"กล้องหน้า":"กล้องหลัง";
   status.setText("กำลังเปิด"+lens);
   if(onlyManual)detectorStatus.setText("เครื่องนี้เปิดกล้องในโหมดถ่ายเอง — ไม่ตรวจจับใบหน้า");
   observedCamera=bound.getCameraInfo().getCameraState();
   observedCamera.observe(this,state->{
    if(closed||token!=session||busy)return;
    CameraState.StateError error=state.getError();
    if(error!=null){
     Log.e(TAG,"CameraX state error "+error.getCode()+"; manualOnly="+onlyManual,error.getCause());
     if(!onlyManual&&error.getCode()==CameraState.ERROR_STREAM_CONFIG){
      // อย่าสลับ use case ภายใน callback ของ CameraX โดยตรง
      preview.post(()->{if(!closed&&session==token&&!busy)bind(true);});return;
     }
     status.setText("กล้องมีปัญหา รหัส "+error.getCode()+" ตรวจสิทธิ์หรือปิดแอปอื่นที่ใช้กล้อง แล้วกดลองใหม่");
    }else if(state.getType()==CameraState.Type.OPEN){
     if(onlyManual)status.setText("เปิด"+lens+"แล้ว ใช้ปุ่มถ่ายภาพด้วยตนเองได้");
     else if(waitingForNext)status.setText("เปิด"+lens+"แล้ว กดเตรียมถ่ายรูปถัดไปเพื่อเริ่มตรวจจับ");
     else if(detectedFrames==0)status.setText("เปิด"+lens+"แล้ว กำลังตรวจจับใบหน้า");
    }
   });
  }catch(RuntimeException e){
   Log.e(TAG,"CameraX bind; manualOnly="+onlyManual,e);
   stopCameraSession();
   if(!onlyManual&&hasCameraPermission())bind(true);
   else status.setText("เปิดกล้องไม่ได้ กรุณาตรวจสิทธิ์กล้องและลองเปิดใหม่");
  }
 }
 @androidx.annotation.OptIn(markerClass=ExperimentalGetImage.class)
 void attachAnalyzer(ImageAnalysis a,long token){
  // เก็บเฉพาะเฟรมล่าสุด ทำทีละเฟรม และคืน ImageProxy ทันทีที่ ML Kit ใช้เสร็จ
  // ไม่ต้องรอคิวหน้าจอเพื่อคืนเฟรม ไม่เปลี่ยนความละเอียดของภาพที่กดถ่าย
  a.setAnalyzer(analysisWorker,frame->{
   if(analysisToken!=token){frame.close();return;}
   long started=SystemClock.elapsedRealtime(),life=foregroundEpoch,sequence=frameSequence.incrementAndGet();
   int w,h;
   try{
    android.media.Image image=frame.getImage();
    if(image==null){frame.close();deliverFrame(token,life,started,sequence,-1,null,0,0);return;}
    int rotation=frame.getImageInfo().getRotationDegrees();
    w=rotation%180==0?frame.getWidth():frame.getHeight();
    h=rotation%180==0?frame.getHeight():frame.getWidth();
    guide.process(InputImage.fromMediaImage(image,rotation)).addOnCompleteListener(INLINE_RESULT,t->{
     int count=-1;Rect box=null;
     try{
      if(analysisToken==token&&t.isSuccessful()){
       List<Face> faces=t.getResult();count=faces.size();
       if(count==1)box=new Rect(faces.get(0).getBoundingBox());
      }
     }catch(RuntimeException e){count=-1;Log.w(TAG,"Face analysis result",e);}
     finally{frame.close();}
     deliverFrame(token,life,started,sequence,count,box,w,h);
    });
   }catch(RuntimeException e){frame.close();Log.w(TAG,"Face analysis request",e);deliverFrame(token,life,started,sequence,-1,null,0,0);}
  });
 }
 void deliverFrame(long token,long life,long started,long sequence,int count,Rect box,int w,int h){
  if(analysisToken!=token)return;
  main.execute(()->{
   if(!validCameraFrame(token)||life!=foregroundEpoch||sequence<=lastDeliveredFrame)return;
   lastDeliveredFrame=sequence;
   if(SystemClock.elapsedRealtime()-started>MAX_FRAME_AGE_MS){frameInvalid("ผลเฟรมเก่าเกินไป กำลังรอผลใหม่");return;}
   if(count<0)frameInvalid("ตรวจจับใบหน้าไม่สำเร็จ");
   else locate(count,box,w,h);
  });
 }
 void detachAnalysis(){analysisToken=-1;if(activeAnalysis!=null){activeAnalysis.clearAnalyzer();activeAnalysis=null;}}
 boolean cameraForeground(){return getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED);}
 boolean validCameraFrame(long token){return !closed&&!busy&&!waitingForNext&&camera!=null&&session==token&&cameraForeground();}
 void setGuideStatus(String text){
  // ตัวนับอัปเดตทุกผล แต่ไม่ตั้ง live region ที่ตัวนับ เพื่อไม่ให้ TalkBack พูดถี่จนกลบเสียงทิศ
  detectedFrames++;detectorStatus.setText("เฟรมตรวจจับ: "+detectedFrames);
  if(!text.contentEquals(status.getText()))status.setText(text);
 }
 void frameInvalid(String text){wasCentered=centerCueStarted=false;myVoice.stop();setGuideStatus(text);}
 void locate(int faceCount,Rect r,int w,int h){
  if(faceCount==0){frameInvalid("ไม่พบใบหน้า");return;}
  if(faceCount!=1){frameInvalid("พบหลายใบหน้า กรุณาให้เหลือหนึ่งคน");return;}
  if(r==null||w<=0||h<=0){frameInvalid("ตรวจจับใบหน้าไม่สำเร็จ");return;}
  float x=r.exactCenterX()/w,y=r.exactCenterY()/h;if(front)x=1-x;
  // ไม่ทิ้งใบหน้าที่ตรวจพบเพียงเพราะใบหน้าเล็ก ใช้เกณฑ์กึ่งกลางเดียวกันทุกระยะ
  float dx=x-.5f,dy=y-.5f;boolean insideX=Math.abs(dx)<=.12f,insideY=Math.abs(dy)<=.13f;
  if(insideX&&insideY){
   setGuideStatus("พบใบหน้าอยู่ตรงกลาง — หยุดยิ้ม");
   if(!wasCentered){myVoice.stopDirections();wasCentered=true;}
   if(!centerCueStarted){
    long token=session;
    centerCueStarted=true;
    // เมื่อจบเสียงให้ถ่ายตรงจาก callback ไม่รอเฟรมใหม่และไม่ตรวจตำแหน่งซ้ำ
    // ถ้าไม่มีไฟล์ MyVoice เรียก callback ทันที; หากไม่พบหน้า ระบบหยุดเสียงและยกเลิก callback
    if(!myVoice.playFromEvent("center",()->{if(validCameraFrame(token))capture();}))centerCueStarted=false;
   }
   return;
  }
  wasCentered=false;
  String horizontal=insideX?"":dx<0?"ซ้าย":"ขวา",vertical=insideY?"":dy<0?"บน":"ล่าง";
  if(!insideX)myVoice.playDirection(dx<0?"left":"right");
  if(!insideY)myVoice.playDirection(dy<0?"up":"down");
  setGuideStatus("พบใบหน้าอยู่ด้าน"+horizontal+vertical+"ของภาพ");
  // ไม่หยุดเสียงของทิศเดิมเมื่อทิศเปลี่ยน; ตัวเล่นแต่ละไฟล์ไม่อนุญาตให้ทับตัวเอง
 }
 void prepareNextPhoto(){
  if(busy||closed)return;
  waitingForNext=false;wasCentered=centerCueStarted=false;myVoice.stop();
  if(!hasCameraPermission()){showPermissionHelp();return;}
  if(camera==null){startCamera();return;}
  analysisToken=activeAnalysis==null?-1:session;
  status.setText(activeAnalysis==null?"พร้อมถ่ายภาพด้วยตนเอง":"พร้อมถ่ายรูปถัดไป กำลังตรวจจับใบหน้า");
 }
 void capture(){
  if(camera==null||busy||!cameraForeground())return;
  if(!hasCameraPermission()){showPermissionHelp();return;}
  busy=true;analysisToken=-1;foregroundEpoch++;myVoice.stop();
  status.setText("กำลังถ่ายภาพ");
  ContentValues photo=new ContentValues();
  photo.put(MediaStore.Images.Media.DISPLAY_NAME,"CameraGuide-"+System.currentTimeMillis()+".jpg");
  photo.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
  photo.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/CameraGuide");
  try{
   camera.setTargetRotation(displayRotation());
   ImageCapture.OutputFileOptions output=new ImageCapture.OutputFileOptions.Builder(
    getContentResolver(),MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),photo).build();
   camera.takePicture(output,main,new ImageCapture.OnImageSavedCallback(){
    @Override public void onError(ImageCaptureException e){
     if(!closed){Log.e(TAG,"ImageCapture error "+e.getImageCaptureError(),e);captureFailed();}
    }
    @Override public void onImageSaved(ImageCapture.OutputFileResults result){
     if(closed)return;
     busy=false;waitingForNext=true;wasCentered=centerCueStarted=false;
     if(cameraForeground())myVoice.playFromEvent("shutter",null);
     status.setText("บันทึกรูปลงแกลเลอรีแล้ว กดเตรียมถ่ายรูปถัดไปเพื่อเปิดการจับใบหน้าอีกครั้ง");
     detectorStatus.setText("พักการตรวจจับหลังบันทึกภาพ");
    }
   });
  }catch(RuntimeException e){Log.e(TAG,"Capture request",e);captureFailed();}
 }
 void captureFailed(){busy=false;wasCentered=centerCueStarted=false;session++;stopCameraSession();status.setText("ถ่ายไม่สำเร็จ กรุณากดเปิดกล้องเพื่อลองใหม่");}
 interface Choice{void apply(int value);}
 void choose(String title,String[] entries,int index,Choice c){new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(entries,index,(d,i)->{d.dismiss();c.apply(i);}).setNegativeButton("ยกเลิก",null).show();}
 @Override protected void onStop(){super.onStop();analysisToken=-1;foregroundEpoch++;wasCentered=centerCueStarted=false;myVoice.stop();}
 @Override protected void onDestroy(){closed=true;session++;stopCameraSession();analysisWorker.shutdown();guide.close();myVoice.close();super.onDestroy();}
}
