package org.openenglish.reader;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Integrated English pathway. Existing Studio and continuous conversation remain available. */
public final class JourneyActivity extends Activity {
 private static final int INK=0xff18263a,MUTED=0xff536176,PAPER=0xfff5f6fa,ACCENT=0xff5948cf;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final LessonRecorder recorder=new LessonRecorder();
 private JourneyState state;private JSONObject catalog,lesson;private JSONArray lessons,levels;
 private LinearLayout page;private TextView status;private TextToSpeech tts;private boolean ttsReady,busy,destroyed;
 private MediaPlayer player;private CloudClient.Job job;private Runnable jobDeadline;private int generation,phraseIndex;private String screen="home";
 private boolean loopPlayed,loopRevealed,loopRecorded,loopReplayed;private Button loopNext;
 private File take;private EditText chatInput;private boolean review;private String chatUnit="";
 private final Map<String,String> unsavedDrafts=new HashMap<>();
 private JourneyPhoneEngine.Control phoneControl;private String drillText;private LinearLayout phoneResults;
 private interface Action{void run()throws Exception;}
 private interface Work{String run(CloudClient.Job job)throws Exception;}
 private interface Result{void accept(String result)throws Exception;}
 @Override public void onCreate(Bundle saved){
  super.onCreate(saved);getWindow().setStatusBarColor(PAPER);getWindow().setNavigationBarColor(PAPER);
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
  if(Build.VERSION.SDK_INT<26)getWindow().setNavigationBarColor(INK);
  try{catalog=new JSONObject(read(getAssets().open("journey/course.json"),300000));lessons=catalog.getJSONArray("lessons");levels=catalog.getJSONArray("levels");state=new JourneyState(this);}
  catch(Exception e){new AlertDialog.Builder(this).setTitle("学习记录未能打开").setMessage("未覆盖原有记录。你仍可打开原有工作室。\n"+e.getMessage()).setPositiveButton("打开工作室",(d,w)->{startActivity(new Intent(this,StudioActivity.class));finish();}).setNegativeButton("关闭",(d,w)->finish()).show();return;}
  tts=new TextToSpeech(this,result->main.post(()->{if(destroyed)return;if(result==TextToSpeech.SUCCESS){int lang=tts.setLanguage(Locale.US);ttsReady=lang>=TextToSpeech.LANG_AVAILABLE;}}));
  restorePage(saved);
 }
 private void restorePage(Bundle saved){
  JourneyState.Page p=JourneyState.Page.decode(saved==null?null:saved.getString("journey_page"));
  if(!p.unit.isEmpty())lesson=find(p.unit);phraseIndex=p.phrase;review=p.review;
  switch(p.screen){
   case "route":route();break;case "placement":placement();break;case "unit":unit();break;
   case "loop":loopPractice();break;case "listen":listenQuiz(phraseIndex);break;case "practice":practice();break;case "conversation":conversation();break;
   case "review":reviewList();break;case "mistakes":mistakes(false);break;case "words":words("",20);break;case "lab":lab();break;case "progress":progress();break;
   case "settings":settings();break;case "drill":drill(p.word);break;default:home();
  }
 }
 @Override protected void onSaveInstanceState(Bundle out){
  rememberDraft();
  try{out.putString("journey_page",JourneyState.Page.of("word".equals(screen)?"words":screen,lesson==null?"":id(),phraseIndex,review,drillText==null?"":drillText).encode());}
  catch(JSONException ignored){ /* Missing transient state falls back to home. */ }
  super.onSaveInstanceState(out);
 }
 private int dp(int x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
 private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 private void failure(Exception e){getSharedPreferences("journey_diagnostics",0).edit().putString("last",JourneyCore.diagnostic(e)).apply();}
 private void safely(Action a){try{JourneyCore.engineCall(()->{a.run();return null;});}catch(Exception e){failure(e);notice("操作未完成",safeError(e));}}
 private String safeError(Exception e){String m=e.getMessage();if(m==null)return "请重试；原有学习进度保留。";if(m.contains("http")||m.length()>240)return "服务或文件处理失败，请检查配置与连接后重试。";return m;}
 private void notice(String title,String text){if(!isFinishing()&&!destroyed)new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("知道了",null).show();}
 private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1.08f);t.setPadding(0,dp(5),0,dp(7));t.setTextIsSelectable(true);return t;}
 private void line(String s){page.addView(text(s,16,MUTED));}
 private void title(String s){TextView t=text(s,26,INK);t.setTypeface(null,Typeface.BOLD);page.addView(t);}
 private LinearLayout card(String heading,String body){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(17),dp(12),dp(17),dp(14));c.setBackground(bg(Color.WHITE,16));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(8),0,dp(8));page.addView(c,p);TextView h=text(heading,19,INK);h.setTypeface(null,Typeface.BOLD);c.addView(h);if(!body.isEmpty())c.addView(text(body,16,MUTED));return c;}
 private Button button(LinearLayout into,String label,Action a,boolean primary){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(primary?Color.WHITE:ACCENT);b.setMinHeight(dp(50));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setBackground(bg(primary?ACCENT:0xffeeebff,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(3));into.addView(b,p);b.setOnClickListener(v->safely(a));return b;}
 private Button button(String label,Action a){return button(page,label,a,false);}
 private void rememberDraft(){
  if("conversation".equals(screen)&&chatInput!=null&&!chatUnit.isEmpty())unsavedDrafts.put(chatUnit,chatInput.getText().toString());
  Iterator<Map.Entry<String,String>> it=unsavedDrafts.entrySet().iterator();
  while(it.hasNext()){Map.Entry<String,String> e=it.next();try{state.draft(e.getKey(),e.getValue());it.remove();}catch(Exception error){Toast.makeText(this,"草稿暂未保存，请检查剩余空间；本次打开期间仍可继续编辑。",Toast.LENGTH_LONG).show();break;}}
 }
 private void view(String key,String heading){
  rememberDraft();stopTasks();deleteTake();screen=key;loopPlayed=false;loopRevealed=false;loopRecorded=false;loopReplayed=false;loopNext=null;drillText=null;phoneResults=null;chatUnit="";
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(PAPER);root.setPadding(dp(18),dp(10),dp(18),0);
  LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
  TextView brand=text("EVERYONE  /  学会交流",13,ACCENT);brand.setTypeface(null,Typeface.BOLD);bar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
  Button back=new Button(this);back.setText("首页");back.setTextColor(ACCENT);back.setMinHeight(dp(48));back.setOnClickListener(v->home());bar.addView(back);root.addView(bar);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);page=new LinearLayout(this);page.setOrientation(1);page.setPadding(0,0,0,dp(28));scroll.addView(page);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);title(heading);status=null;chatInput=null;
 }
 private void home(){
  if(state==null)return;view("home","每天开口，逐步说自在");
  JSONObject level=levels.optJSONObject(state.level());line(level.optString("name")+" · 已练习完成 "+state.completed()+" / 48 单元");
  int due=state.due(System.currentTimeMillis()).size();
  LinearLayout quick=card("马上开口 · 不用找视频或配置 API",
      "英语内置 144 句示范：精听 → 跟读 → 盲听 → 复述 → 间隔复习。无需账号、模型或 API；粤语和日语示范使用系统语音。");
  JourneyState.Page next=state.nextLoop();
  String nextLabel=next.unit.isEmpty()?"英语 · 五步听说训练"
      :"英语 · 继续训练 · "+find(next.unit).optString("title")+" 第 "+(next.phrase+1)+" 句";
  button(quick,nextLabel,this::openLoop,true);
  button(quick,"粤语 · 立即跟读",()->openFastPractice("yue"),false);
  button(quick,"日语 · 影视口语速练",()->openFastPractice("ja"),false);
  button(quick,"英语 · 日常表达速练",()->openFastPractice("en"),false);
  LinearLayout c=card("今天的练习 · 约 20 分钟","先复习，再学新内容，最后脱稿交流。进度记录练习表现，不等于英语等级认证。");
  button(c,due>0?"先复习 · "+due+" 句待练":"开始今日课程",()->{if(due>0)reviewList();else openLoop();},true);
  button(c,"错题本 · "+state.mistakeKeys(false).size()+" 句待巩固",()->mistakes(false),false);
  List<JourneyState.StudyWord> collected=state.words("");
  button(c,"我的词卡 · "+collected.size()+" 张",()->words("",20),false);
  button(c,"我的学习路线",this::route,false);
  LinearLayout goal=card("这一阶段要能做到",level.optString("canDo"));button(goal,"选择起点 / 自测任务",this::placement,false);
  button("场景交流 · AI 对话",()->{if(lesson==null)lesson=nextLesson();conversation();});
  button("纠音训练室",this::lab);button("间隔复习 · "+due+" 句",this::reviewList);
  button("进步与阶段挑战",this::progress);button("设置、模型与备份",this::settings);
  button("影视精听 · 双语字幕 / 逐句复读",()->startActivity(new Intent(this,JourneyImmersionActivity.class)));
  button("原有工作室 · 阅读 / 听写 / 素材 / 多语言",()->startActivity(new Intent(this,StudioActivity.class)));
 }
 private void openFastPractice(String language){
  startActivity(new Intent(this,JourneyImmersionActivity.class)
      .putExtra("quickLanguage",language));
 }
 private JSONObject nextLesson(){for(int i=state.level()*8;i<(state.level()+1)*8;i++){JSONObject u=lessons.optJSONObject(i);if(!state.complete(u.optString("id")))return u;}return lessons.optJSONObject(state.level()*8);}
 private void openNext(){lesson=nextLesson();unit();}
 private void openLoop(){
  JourneyState.Page next=state.nextLoop();
  if(!next.unit.isEmpty()){
   lesson=find(next.unit);phraseIndex=next.phrase;loopPractice();
  }else if(!state.due(System.currentTimeMillis()).isEmpty())reviewList();
  else route();
 }
 private void route(){view("route","从第一句话到深入交流");line("可自由选择起点。每单元：听懂 → 跟读纠音 → 脱稿回忆 → 场景运用。48 单元是核心训练路线，需要持续扩展真实听说输入。");for(int l=0;l<6;l++){final int index=l;JSONObject lv=levels.optJSONObject(l);LinearLayout c=card(lv.optString("name"),lv.optString("goal"));button(c,"练习这一阶段",()->{state.level(index);openNext();},true);for(int j=0;j<8;j++){final JSONObject u=lessons.optJSONObject(l*8+j);button(c,(state.complete(u.optString("id"))?"✓ ":"")+String.format(Locale.US,"%02d",l*8+j+1)+"  "+u.optString("title"),()->{lesson=u;unit();},false);}}}
 private void placement(){view("placement","先选一个真实起点");line("不会英语请从零基础开始。如果已有基础，选择你能不看稿完成的任务的下一阶段。这是自选起点，不是测评证书；可以随时调整。");for(int i=0;i<6;i++){final int l=i;JSONObject v=levels.optJSONObject(i);LinearLayout c=card(v.optString("name"),v.optString("canDo"));button(c,"从这里开始",()->{state.level(l);openNext();},true);}}
 private String id(){return lesson.optString("id");}
 private JSONObject sentence(int n){return lesson.optJSONArray("sentences").optJSONObject(n);}
 private void unit(){view("unit",lesson.optString("title"));
  LinearLayout flow=card("五步听说训练", "精听、跟读、盲听、复述，完成后自动安排复习。每句保留已完成的步骤。");
  for(int i=0;i<3;i++){final int n=i;int step=state.loopStage(id(),n);button(flow,"第 "+(n+1)+" 句 · "+new String[]{"精听","跟读","盲听","复述","已完成，可回顾"}[step],()->{phraseIndex=n;loopPractice();},i==0);}line(levels.optJSONObject(lesson.optInt("level")).optString("name"));card("先理解这个表达",lesson.optString("note"));card("今天的发音重点",lesson.optString("focus"));
  for(int i=0;i<3;i++){final int n=i;JSONObject s=sentence(i);JSONObject c=state.card(id()+"_"+i);LinearLayout box=card((i+1)+"  "+s.optString("en"),s.optString("zh")+(c==null?"":"\n已开口 "+c.optInt("attempts")+" 次 · "+(c.optBoolean("assessed")?"最近有音频评测":"最近为识别/回听练习")));button(box,"听懂这句话",()->listenQuiz(n),false);button(box,"跟读、纠音和脱稿",()->{phraseIndex=n;review=false;practice();},true);button(box,"存为词卡",()->editWord(null,JourneyCore.sampleKey(id(),n),false),false);}
  LinearLayout task=card("把句子变成自己的话",lesson.optString("task"));button(task,"进入场景对话",this::conversation,true);button("返回学习路线",this::route);
 }
 private void listenQuiz(int n){
  view("listen","先听，再选意思");phraseIndex=n;String en=sentence(n).optString("en");line("第 "+(n+1)+" 句 · 请先完整听示范，再选择意思。");status=text("内置音频，无需系统语音或网络。",16,MUTED);page.addView(status);final boolean[] heard={false};
  button("播放英语",()->playSample(en,1f,()->{heard[0]=true;status.setText("已听完，请选择意思。");}));button("慢速听",()->playSample(en,.78f,()->{heard[0]=true;status.setText("已听完，请选择意思。");}));List<Integer> options=new ArrayList<>(Arrays.asList(0,1,2));Collections.shuffle(options);
  final boolean[] answered={false};
  final List<Button> choices=new ArrayList<>();
  Button saveAnswer=button("存为词卡",()->editWord(null,JourneyCore.sampleKey(id(),n),false));
  saveAnswer.setEnabled(false);
  for(int x:options){
   Button choice=button(sentence(x).optString("zh"),()->{
    if(answered[0])return;
    if(!heard[0]){status.setText("请先完整播放示范，再作答。");return;}
    if(x==n){
     state.mark(id(),"heard",1<<n);answered[0]=true;
     for(Button option:choices)option.setEnabled(false);
     saveAnswer.setEnabled(true);
     status.setText("意思选对了。\n"+en+"\n接着进入跟读。");
    }else{
     state.missedListening(id(),n,false,System.currentTimeMillis());
     choices.get(options.indexOf(x)).setEnabled(false);
     status.setText("已记入错题本。再听一次，注意关键词。");
    }
   });
   choices.add(choice);
  }
  page.removeView(saveAnswer);page.addView(saveAnswer);
  button("进入跟读",()->{phraseIndex=n;review=false;practice();});button("返回本单元",this::unit);
 }
 /** Native guided loop, inspired by Echo-Loop's documented stages; no upstream code or SDK. */
 private void loopPractice(){
  final int step=state.loopStage(id(),phraseIndex);
  try{state.rememberLoop(id(),phraseIndex);}
  catch(Exception e){failure(e);Toast.makeText(this,"训练位置暂未保存，请检查存储空间。",Toast.LENGTH_LONG).show();}
  final String en=sentence(phraseIndex).optString("en"),zh=sentence(phraseIndex).optString("zh");
  view("loop",new String[]{"1 / 5 · 精听","2 / 5 · 跟读","3 / 5 · 盲听","4 / 5 · 复述","5 / 5 · 间隔复习"}[step]);
  line(lesson.optString("title")+" · 第 "+(phraseIndex+1)+" / 3 句");
  line("精听 → 跟读 → 盲听 → 复述 → 复习 · 已完成的步骤自动保存");
  if(step==4){
   card("这一句已完成",en+"\n"+zh);JSONObject c=state.card(id()+"_"+phraseIndex);
   card("按时再回忆",c==null?"可在间隔复习页查看计划。":"下次复习："+android.text.format.DateFormat.format("MM-dd HH:mm",c.optLong("due"))+"\n依据自评安排，不代表发音或理解通过自动测评。");
   button(page,"继续五步训练",this::openLoop,true);
   button("存为词卡",()->editWord(null,JourneyCore.sampleKey(id(),phraseIndex),false));
   button("查看到期复习",this::reviewList);button("返回本单元",this::unit);return;
  }
  if(step==3){line("用英文表达下面的意思，可以换细节；尽量不用背原句。");line(zh);line(lesson.optString("task"));}
  TextView transcript=text(step==1?en+"\n"+zh:"文本已隐藏，先听或先尝试说出来。",23,INK);page.addView(transcript);
  status=text(step==0?"先完整听一遍，再查看文本，确认词义与发音。":step==1?"听示范，录一句，再完整回听自己的声音。":step==2?"先不看任何文本，完整听一遍，在心里说出意思，再核对。":"不看英文录一句，完整回听，再诚实选择是否能表达。",16,MUTED);page.addView(status);
  if(step!=3){
   button(page,step==2?"播放 · 隐藏文本盲听":"播放完整示范",()->{if(step==2){transcript.setText("文本已隐藏，请专注听声音。");loopRevealed=false;loopPlayed=false;updateLoopNext();}playSample(en,1f,()->{loopPlayed=true;status.setText(step==2?"已听完，先想出意思，再查看文本核对。":"已听完，可查看文本或录音练习。");updateLoopNext();});},true);
   button("慢速听 · 0.78 倍",()->{if(step==2){transcript.setText("文本已隐藏，请专注听声音。");loopRevealed=false;loopPlayed=false;updateLoopNext();}playSample(en,.78f,()->{loopPlayed=true;status.setText("慢速示范播放完成。");updateLoopNext();});});
  }
  if(step==0||step==1)button("存为词卡",()->{
   if(step==0&&!loopRevealed)throw new IOException("请先听完并查看原句");
   editWord(null,JourneyCore.sampleKey(id(),phraseIndex),false);
  });
  if(step!=1)button(step==3?"需要提示 · 查看 / 隐藏原句":"查看 / 隐藏文本",()->{
   if((step==0||step==2)&&!loopPlayed)throw new IOException("请先完整听一次示范，再查看文本");
   boolean hidden=!transcript.getText().toString().equals(en+"\n"+zh);transcript.setText(hidden?en+"\n"+zh:"文本已隐藏，请尝试回忆。");if(hidden)loopRevealed=true;updateLoopNext();
  });
  if(step==1||step==3){
   card(step==1?"本句发音重点":"复述检查",step==1?lesson.optString("focus"):"是否表达了主要意思？是否漏掉关键词？能否换一个人名、地点或时间再说？可回看原句学习，之后隐藏文本再试。");
   line("仅使用本地录音回听，不上传，不需要纠音模型，不生成 AI 分数。每次最多 12 秒。");
   button(page,"● 开始录音",()->record(false,true),true);
   button("■ 结束录音 / 停止播放",()->{if(recorder.busy())recorder.finish();else{stopTasks();status.setText("已停止，可重新播放或录音。");}});
   button("回听我的录音",this::playTake);
  }
  String label=new String[]{"已理解 · 进入跟读","已回听 · 进入盲听","已核对，能听懂 · 进入复述","不看原句能表达 · 安排复习"}[step];
  loopNext=button(page,label,()->{
   if(!loopReady(step))throw new IOException("请先完成本步骤的播放、核对或录音回听");
   if(step==3)state.loopRecall(id(),phraseIndex,true,System.currentTimeMillis());else state.loopAdvance(id(),phraseIndex,step);loopPractice();
  },true);updateLoopNext();
  if(step==3)button("还说不出 · 10 分钟后重练",()->{if(!loopReady(step))throw new IOException("请先录一次并回听，再进行自评");state.loopRecall(id(),phraseIndex,false,System.currentTimeMillis());loopPractice();Toast.makeText(this,"已记入错题本，10 分钟后可复习。",Toast.LENGTH_LONG).show();});
  if(step==2)button("还没听懂 · 返回精听",()->{
   if(!loopPlayed)throw new IOException("请先完整听一遍，再判断是否听懂");
   state.missedListening(id(),phraseIndex,true,System.currentTimeMillis());loopPractice();
   Toast.makeText(this,"已记入错题本",Toast.LENGTH_SHORT).show();
  });
  button("停止播放 / 取消录音",()->{stopTasks();status.setText("已停止。当前步骤保留，可再次开始。");});
  line("文本核对、听懂与能表达由你自评；录音有声音不等于发音正确。自动纠音可从本单元的纠音练习另行启用。");
  button("返回本单元",this::unit);
 }
 private boolean loopReady(int step){return JourneyCore.loopReady(step,loopPlayed,loopRevealed,loopRecorded,loopReplayed);}
 private void updateLoopNext(){if(loopNext!=null){boolean ready=loopReady(state.loopStage(id(),phraseIndex));loopNext.setEnabled(ready);loopNext.setAlpha(ready?1f:.45f);}}
 private void practice(){
  view("practice",review?"到期复习 · 先回忆再看答案":"听示范，开口，再改进");
  JSONObject s=sentence(phraseIndex);String en=s.optString("en"),zh=s.optString("zh");line(lesson.optString("title")+" · 第 "+(phraseIndex+1)+" 句");line(zh);
  TextView target=text(review?"英文已隐藏，请先试着说出来。":en,26,INK);page.addView(target);
  button("显示 / 隐藏英文",()->target.setText(target.getText().toString().equals(en)?"英文已隐藏，请先试着说出来。":en));
  button("听正常示范",()->speak(en,1f));button("听慢速示范",()->speak(en,.78f));
  card("发音提示",lesson.optString("focus"));String mode=assessmentMode();
  line(mode.equals("openpronounce")?"开源离线纠音：音频留在手机，识别疑似错音并给出练法。首次使用需安装约 357 MB 模型。":mode.equals("azure")?"音素评测已启用：录音将发送至你配置的 Azure Speech 服务。参考口音为美式英语。":mode.equals("manual")?"录音回听模式：不上传，不生成发音分数。":"识别对照模式：比较识别文本；识别一致不表示音素正确。" );
  status=text("每次最多录 12 秒。长句请正常语速说；录满会自动结束。",16,MUTED);page.addView(status);phoneResults=new LinearLayout(this);phoneResults.setOrientation(1);page.addView(phoneResults);
  button(page,"● 开始录音",()->record(false),true);button("■ 结束录音 / 停止处理",()->{if(recorder.busy())recorder.finish();else{stopTasks();status.setText("已停止，可重新录音。");}});
  button("回听我的录音",this::playTake);
  JSONObject previous=state.card(id()+"_"+phraseIndex);if(previous!=null)card("上次反馈",previous.optString("feedback"));
  button("脱稿能说出 · 安排复习",()->rate(true));button("还说不出 · 10 分钟后重练",()->rate(false));
  line("请先隐藏英文，用自己的声音回忆，再选择。‘能说出’是自评记忆表现，不会被记作音素正确。");
  if(!review)button("存为词卡",()->editWord(null,JourneyCore.sampleKey(id(),phraseIndex),false));
  button("纠音方式与服务设置",this::settings);button("返回本单元",this::unit);
 }
 private void rate(boolean good)throws Exception{
  String key=id()+"_"+phraseIndex;state.recall(key,good,System.currentTimeMillis());
  int stage=state.card(key).optInt("stage");String delay=stage==0?"10 分钟":JourneyCore.INTERVALS[stage]+" 天";
  if(review){reviewList();Toast.makeText(this,(good?"":"已记入错题本。")+"已安排 "+delay+" 后复习",Toast.LENGTH_LONG).show();}
  else notice("复习已安排",delay+" 后再试。"+(state.complete(id())?"本单元的听辨、开口和自评回忆已完成，接着做脱稿对话。":"继续完成本单元其余句子和听辨。"));
 }
 private void reviewList(){view("review","间隔复习");List<String> due=state.due(System.currentTimeMillis());line("按自评回忆安排：10 分钟 → 1 / 3 / 7 / 14 / 30 天。提前重复不会跳级；想不起来会回到短间隔。");if(due.isEmpty()){card("暂时没有到期句子","今天可以学一课，再用它完成三轮场景交流。");button("继续五步训练",this::openLoop);}for(String key:due){String unitId=key.substring(0,3);int n=Integer.parseInt(key.substring(4));JSONObject u=find(unitId);LinearLayout c=card(u.optString("title"),u.optJSONArray("sentences").optJSONObject(n).optString("zh"));button(c,"先脱稿回忆",()->{lesson=u;phraseIndex=n;review=true;practice();},true);}}
 private JSONObject sourceSentence(String key){
  JSONObject sourceLesson=find(key.substring(0,3));
  return sourceLesson.optJSONArray("sentences").optJSONObject(key.charAt(4)-'0');
 }
 private void mistakes(boolean mastered){
  view("mistakes",mastered?"已掌握的错题":"错题本");
  button(mastered?"返回待巩固":"查看已掌握",()->mistakes(!mastered));
  List<String> keys=state.mistakeKeys(mastered);
  if(keys.isEmpty())line(mastered?"暂无已掌握的错题。":"听辨答错、盲听没听懂或脱稿说不出时，原句会自动收录。");
  for(String key:keys){
   JSONObject row=state.mistake(key),source=sourceSentence(key);
   LinearLayout box=card(source.optString("zh"),"听辨 "+row.optInt("listen")+" 次 · 复述 "+row.optInt("speak")+" 次");
   button(box,"重做听辨",()->{lesson=find(key.substring(0,3));listenQuiz(key.charAt(4)-'0');},true);
   if(row.optInt("speak")>0)button(box,"重新练说",()->{
    lesson=find(key.substring(0,3));phraseIndex=key.charAt(4)-'0';review=true;practice();
   },false);
   button(box,"查看原句并听示范",()->{
    new AlertDialog.Builder(this).setTitle("原句").setMessage(source.optString("en")+"\n"+source.optString("zh"))
        .setPositiveButton("听示范",(d,w)->safely(()->playSample(source.optString("en"),1f,null)))
        .setNegativeButton("关闭",null).show();
   },false);
   button(box,"存为词卡",()->editWord(null,key,false),false);
   button(box,mastered?"移回待巩固":"已掌握",()->{
    state.markMistakeMastered(key,!mastered);mistakes(mastered);
   },false);
  }
 }
 private void words(String filter,int limit){
  view("words","我的词卡");
  long now=System.currentTimeMillis();
  List<JourneyState.StudyWord> all=state.words("");
  int due=0;for(JourneyState.StudyWord word:all)if(word.due<=now)due++;
  line(all.size()+" 张词卡 · "+due+" 张待复习");
  button("新增词卡",()->editWord(null,"",true));
  if(due>0)button(page,"开始词卡复习",this::nextWord,true);
  EditText search=field(page,"按英文或释义查找",filter,false);
  button("搜索词卡",()->words(search.getText().toString(),20));
  if(!filter.isEmpty())button("清除筛选",()->words("",20));
  List<JourneyState.StudyWord> results=filter.isEmpty()?all:state.words(filter);
  if(results.isEmpty())line(filter.isEmpty()?"可以手动添加，也可以在课程和错题本保存原句中的表达。":"没有匹配的词卡。");
  for(int i=0;i<Math.min(limit,results.size());i++){
   JourneyState.StudyWord word=results.get(i);
   LinearLayout box=card(word.term,word.due<=now?"待复习":"下次复习："+android.text.format.DateFormat.format("MM-dd HH:mm",word.due));
   button(box,"翻开词卡",()->showWord(word, false),false);
   button(box,"编辑词卡",()->editWord(word,word.source,true),false);
  }
  if(results.size()>limit)button("显示更多词卡",()->words(filter,limit+20));
 }
 private void nextWord(){
  List<JourneyState.StudyWord> sorted=state.words("");
  if(sorted.isEmpty()||sorted.get(0).due>System.currentTimeMillis()){
   words("",20);
   Toast.makeText(this,"到期词卡已练完",Toast.LENGTH_SHORT).show();
  }else showWord(sorted.get(0),true);
 }
 private void showWord(JourneyState.StudyWord word,boolean queue){
  view("word","词卡复习");
  card(word.term,"先回忆意思，再查看释义。");
  LinearLayout answer=card("释义",word.meaning);
  if(!word.source.isEmpty()){
   JSONObject source=sourceSentence(word.source);
   answer.addView(text(source.optString("en")+"\n"+source.optString("zh"),16,MUTED));
   button(answer,"听课程原句",()->playSample(source.optString("en"),1f,null),false);
  }else{
   button(answer,"朗读英文",()->speak(word.term,1f),false);
  }
  answer.setVisibility(View.GONE);
  LinearLayout ratings=card("这张记住了吗？","");
  ratings.setVisibility(View.GONE);
  button(ratings,"记住了",()->finishWord(word,true,queue),true);
  button(ratings,"还没记住",()->finishWord(word,false,queue),false);
  button(page,"显示释义",()->{answer.setVisibility(View.VISIBLE);ratings.setVisibility(View.VISIBLE);},true);
  button("返回词卡",()->words("",20));
 }
 private void finishWord(JourneyState.StudyWord word,boolean good,boolean queue)throws Exception{
  state.reviewWord(word.key,good,System.currentTimeMillis());
  if(queue)nextWord();else words("",20);
  if(!good)Toast.makeText(this,"10 分钟后再练这张",Toast.LENGTH_SHORT).show();
 }
 private void editWord(JourneyState.StudyWord editing,String source,boolean fromWords){
  JSONObject sample=source.isEmpty()?null:sourceSentence(source);
  LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(dp(20),dp(12),dp(20),dp(12));
  EditText term=field(fields,"英文词、短语或整句",editing!=null?editing.term:sample==null?"":sample.optString("en"),false);
  EditText meaning=field(fields,"中文释义或记忆提示",editing!=null?editing.meaning:sample==null?"":sample.optString("zh"),false);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(editing==null?"保存词卡":"编辑词卡").setView(fields)
      .setPositiveButton("保存",null).setNegativeButton("取消",null)
      .setNeutralButton(editing==null?null:"删除",editing==null?null:(d,w)->confirmRemoveWord(editing)).create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   try{
    state.saveWord(editing==null?null:editing.key,term.getText().toString(),meaning.getText().toString(),source,System.currentTimeMillis());
    dialog.dismiss();if(fromWords)words("",20);
    Toast.makeText(this,"词卡已保存",Toast.LENGTH_SHORT).show();
   }catch(Exception e){meaning.setError(safeError(e));}
  }));
  dialog.show();
 }
 private void confirmRemoveWord(JourneyState.StudyWord word){
  new AlertDialog.Builder(this).setTitle("删除这张词卡？").setMessage(word.term)
      .setPositiveButton("删除",(d,w)->safely(()->{state.removeWord(word.key);words("",20);}))
      .setNegativeButton("取消",null).show();
 }
 private JSONObject find(String id){for(int i=0;i<lessons.length();i++)if(lessons.optJSONObject(i).optString("id").equals(id))return lessons.optJSONObject(i);throw new IllegalArgumentException("未找到课程");}
 private void lab(){view("lab","纠音训练室");line("目标是让人听懂，并能自然表达。先解决影响理解的音，再练重音、弱读和意群。下面的口形提示是通用指导；你的问题以录音评测与真实交流反馈为准。");
  for(String[] drill:new String[][]{{"θ","think / sink","u06","0"},{"ð","then / den","u04","2"},{"r","right / light","u13","2"},{"v","very / berry","u17","0"},{"ɪ","ship / sheep","u16","0"},{"æ","bad / bed","u14","1"},{"ŋ","sing / sin","u16","0"},{"ʃ","she / see","u09","0"},{"p","cap / cab","u09","0"},{"ə","about / a cup of tea","u09","0"}}){LinearLayout c=card("/"+drill[0]+"/  ·  "+drill[1],JourneyCore.phoneTip(drill[0]));button(c,"听单词对比",()->speak(drill[1].replace("/",", "),.85f),false);for(String word:drill[1].split(" / "))button(c,"纠音练习："+word,()->drill(word),false);button(c,"放进整句练习",()->{lesson=find(drill[2]);phraseIndex=Integer.parseInt(drill[3]);review=false;practice();},false);}
  button("安装开源纠音模型 / 切换评测方式",this::settings);
 }
 private void progress(){view("progress","用交流任务检验进步");card("训练记录",state.completed()+" / 48 单元完成听辨、录音与自评回忆\n"+state.due(System.currentTimeMillis()).size()+" 句到期复习\n此记录不推断 CEFR 等级，也不代表发音已正确。");for(int i=0;i<6;i++){final int l=i;JSONObject v=levels.optJSONObject(i);LinearLayout c=card(v.optString("name")+" · 阶段挑战",v.optString("canDo")+"\n练法：不看稿换一个话题，回应至少五轮；检查是否能追问、澄清和总结。让真实交流对象反馈是否容易理解。");button(c,"开始阶段场景",()->{lesson=lessons.optJSONObject(l*8+7);conversation();},true);}line("进阶需要更多词汇、真实语速与不同说话人的输入。可在原有工作室导入自己的音视频，做听写与跟读，再把话题带入交流。应用不提供真人匹配，也不能保证所有场景零障碍。");}
 private void conversation(){
  view("conversation","把英语用起来");line(levels.optJSONObject(lesson.optInt("level")).optString("name")+" · "+lesson.optString("title"));card("本次任务",lesson.optString("task"));
  chatUnit=id();String draft=unsavedDrafts.containsKey(chatUnit)?unsavedDrafts.get(chatUnit):state.draft(chatUnit);
  JSONArray messages=state.chat(id());for(int i=0;i<messages.length();i++){JSONObject m=messages.optJSONObject(i);String content=m.optString("content");LinearLayout c=card(m.optString("role").equals("user")?"我":"AI 练习伙伴",content);if(m.optString("role").equals("assistant"))button(c,"听这段回复",()->speak(content,1f),false);}
  status=text("可打字，也可录一句后确认文字再发送。AI 可能出错；文字反馈不评判发音。",16,MUTED);page.addView(status);chatInput=new EditText(this);chatInput.setTextColor(INK);chatInput.setTextSize(17);chatInput.setHint("说你自己的话（草稿最多 1500 字），或点“帮我开场”");chatInput.setMinLines(2);chatInput.setMaxLines(6);chatInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);page.addView(chatInput,new LinearLayout.LayoutParams(-1,-2));
  chatInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1500)});chatInput.setText(draft);chatInput.setSelection(chatInput.length());
  button(page,"发送并继续对话",()->send(chatInput.getText().toString()),true);
  if(!state.pendingMessage(id()).isEmpty())button("重试上一条 · 不重复追加消息",this::requestReply);
  button("● 录一句 · 最多 12 秒",()->record(true));button("■ 结束录音 / 停止生成",()->{if(recorder.busy())recorder.finish();else{stopTasks();status.setText("已停止，已保存的对话仍在。");}});
  button("帮我开场",()->send("Please start our role-play with one short question."));
  button("给我中文提示和一句示范",()->send("请用简短中文解释刚才的问题，并给我一句可以参考的英文回答。"));
  button("复盘这段对话",()->send("请用中文简短复盘本次对话：一个我做得好的地方、一个重要的表达修改、一个下一步练习任务。只引用我实际说过的内容；不要从文本评价发音或判定CEFR等级。"));
  button("连续语音模式",()->{StudioStore store=new StudioStore(this);long topic;try{topic=store.addSession(lesson.optString("title"),lesson.optString("scene"));}finally{store.close();}startActivity(new Intent(this,DuplexActivity.class).putExtra("topic",topic));});
  button("新一轮场景",()->new AlertDialog.Builder(this).setTitle("开始新一轮？").setMessage("清空这个场景的最近对话，保留课程与复习记录。可先在设置中导出学习备份。").setPositiveButton("开始",(d,w)->safely(()->{state.clearChat(id());conversation();})).setNegativeButton("取消",null).show());
  button("返回本单元",this::unit);
 }
 private void send(String message)throws Exception{
  if(busy){Toast.makeText(this,"请先结束当前录音或处理",Toast.LENGTH_SHORT).show();return;}
  final String content=message.trim();if(content.isEmpty())return;if(content.length()>1500)throw new IOException("请把内容缩短到 1500 字以内，再分段交流。");
  state.sendMessage(id(),content,chatInput==null?state.draft(id()):chatInput.getText().toString());unsavedDrafts.remove(id());if(chatInput!=null)chatInput.setText(state.draft(id()));conversation();requestReply();
 }
 private void requestReply()throws Exception{
  if(busy){Toast.makeText(this,"请先停止当前处理",Toast.LENGTH_SHORT).show();return;}
  final String unit=id(),pending=state.pendingMessage(unit);if(pending.isEmpty())throw new IOException("当前没有待重试的消息，请先输入内容。");
  JSONArray history=new JSONArray(state.chat(unit).toString());int level=lesson.optInt("level");
  final String system="You are a supportive English role-play partner for a Chinese-speaking learner. Practice band: "+levels.optJSONObject(level).optString("name")+". Scenario: "+lesson.optString("scene")+". "+(level<=1?"Use short everyday sentences, 15-30 words per turn. Offer a brief Chinese hint when needed.":level<=3?"Use natural everyday English, 30-60 words per turn.":"Use varied natural English, 40-90 words per turn, including follow-up questions and clarification.")+" Respond to meaning first, gently recast at most one important language error, and ask one relevant question. Do not merely repeat the lesson. Adapt details and introduce a small unexpected change after several turns. If the learner asks for Chinese help or a recap, comply briefly. Never infer pronunciation, accent, CEFR proficiency, or a score from text. Never invent something the learner said.";
  final String localSystem=JourneyCore.tutorInstruction(level,lesson.optString("title"),sentence(0).optString("en"));
  runJob(j->{String reply;if(LocalAI.enabled(this))reply=LocalAI.chatVoice(this,localSystem,history,j,delta->{});else{SharedPreferences p=getSharedPreferences("connection",0);reply=new CloudClient(this).chat(p.getString("base",""),p.getString("model",""),KeyVault.read(this,"connection"),system,history,j,delta->{});}if(reply==null||reply.trim().isEmpty())throw new IOException("AI 没有返回内容，可点“重试上一条”；已发送的消息保留。");return reply;},result->{state.reply(unit,pending,result.length()>12000?result.substring(0,12000):result);conversation();if(getSharedPreferences("journey_settings",0).getBoolean("autoplay",false))speak(result,1f);},"AI 正在回应，可停止；对话保留最近 30 条。");
 }
 private String assessmentMode(){return JourneyCore.assessmentMode(getSharedPreferences("journey_settings",0).getString("assessment_mode",""));}
 private void record(boolean forChat)throws Exception{record(forChat,false);}
 private void record(boolean forChat,boolean manual)throws Exception{
  final String selectedMode=manual?"manual":assessmentMode();
  if(busy||recorder.busy()){Toast.makeText(this,"当前录音或处理尚未结束",Toast.LENGTH_SHORT).show();return;}
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},91);status.setText("允许权限后，请再次点击开始录音。");return;}
  if(!forChat&&selectedMode.equals("openpronounce")){JourneyPhoneEngine.supported();if(!JourneyPhoneEngine.installed(this))throw new IOException("请先在设置中安装开源纠音模型，约 357 MB；安装后可离线使用。");}
  if("loop".equals(screen)){loopRecorded=false;loopReplayed=false;updateLoopNext();}
  if(phoneResults!=null)phoneResults.removeAllViews();if(tts!=null)tts.stop();releasePlayer();deleteTake();busy=true;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);int token=++generation;status.setText("正在启动麦克风，请等开始提示…");
  boolean started=recorder.start(new LessonRecorder.Listener(){
   public void ready(){post(token,()->status.setText("正在录音，请开始说话。说完点结束，最多 12 秒。"));}
   public void meter(double rms,int ms){post(token,()->status.setText("录音 "+(ms/1000)+" / 12 秒 · "+(rms<.003?"声音较轻，请靠近麦克风":"已收到声音")));}
   public void done(float[] pcm){post(token,()->{finishJob();if(!LocalWav.hasSignal(pcm)){status.setText("没有收到足够清楚的声音，请检查麦克风后重录。");return;}safely(()->processTake(pcm,forChat,selectedMode));});}
   public void error(String error){post(token,()->{finishJob();status.setText(error);});}
  });if(!started){finishJob();status.setText("上次录音正在结束，请稍后再试。");}
 }
 private void post(int token,Runnable r){main.post(()->{if(!destroyed&&generation==token&&!isFinishing())r.run();});}
 private void processTake(float[] pcm,boolean forChat)throws Exception{processTake(pcm,forChat,assessmentMode());}
 private void processTake(float[] pcm,boolean forChat,String mode)throws Exception{
  File file=File.createTempFile("journey-",".wav",getCacheDir());take=file;writeWav(file,pcm);
  final String unit=drillText==null?id():"";final int n=phraseIndex;final String reference=drillText==null?sentence(n).optString("en"):drillText;
  if(!forChat&&mode.equals("openpronounce")){
   final JourneyPhoneEngine.Control control=new JourneyPhoneEngine.Control();phoneControl=control;
   runJob(j->JourneyPhoneEngine.assess(this,pcm,reference,control).toString(),value->{phoneControl=null;JSONObject report=new JSONObject(value);String feedback=JourneyPhones.feedback(report);if(!unit.isEmpty())state.practice(unit,n,feedback,report.optBoolean("usable"));status.setText(feedback);showPhoneWords(report);},"正在离线分析录音中的音素…可随时停止。首次加载模型可能较慢。");return;
  }
  if(!forChat&&mode.equals("manual")){String feedback="已完成录音回听练习，未进行自动音素评测。\n"+(drillText==null?lesson.optString("focus"):"听示范、回听，再重录这个词。");if(!unit.isEmpty())state.practice(unit,n,feedback,false);status.setText(feedback);if("loop".equals(screen)){loopRecorded=true;loopReplayed=false;updateLoopNext();}return;}
  final boolean assessment=!forChat&&mode.equals("azure");
  runJob(j->{try{if(assessment){SharedPreferences p=getSharedPreferences("assessment",0);JSONObject result=new CloudClient(this).assess(p.getString("region",""),KeyVault.read(this,"assessment"),file,reference,j);JourneyFeedback f=JourneyFeedback.parse(result);if(!f.usable)throw new IOException(f.text);return f.text;}
   SharedPreferences p=getSharedPreferences("speech",0);JSONObject result=new CloudClient(this).transcribe(p.getString("base",""),p.getString("model",""),KeyVault.read(this,"speech"),file,false,j);String heard=result.optString("text").trim();if(heard.isEmpty())throw new IOException("没有识别到文字。请重录，或在设置切换为录音回听模式。");return heard;
  }finally{ /* The last take remains available until leaving this page. */ }},result->{if(forChat){chatInput.setText(result);status.setText("请检查识别文字，确认后点发送。");}else{String feedback=assessment?result:"识别到："+result+"\n\n"+JourneyCore.difference(reference,result)+"\n\n本课提示："+(drillText==null?lesson.optString("focus"):"先听单词示范，再慢速模仿。");if(!unit.isEmpty())state.practice(unit,n,feedback,assessment);status.setText(feedback);}},assessment?"正在分析音频中的单词与音素…":"正在识别录音；失败时可以回听，或切换录音回听模式。");
 }

 private void drill(String target){
  view("drill","易混音 · 听清再说");drillText=target;title(target);line("先听示范，再单独读这个词。开源模型可能误报短词，结合回听判断。当前使用设置中选择的纠音方式。");
  button("听正常示范",()->speak(target,1f));button("听慢速示范",()->speak(target,.78f));status=text("准备好后开始录音，至少说满半秒。",16,MUTED);page.addView(status);phoneResults=new LinearLayout(this);phoneResults.setOrientation(1);page.addView(phoneResults);
  button(page,"● 开始录音",()->record(false),true);button("■ 结束录音 / 停止处理",()->{if(recorder.busy())recorder.finish();else{stopTasks();status.setText("已停止，可重新录音。");}});button("回听我的录音",this::playTake);button("纠音方式与服务设置",this::settings);button("返回纠音训练室",this::lab);
 }
 private void showPhoneWords(JSONObject report){
  if(phoneResults==null)return;phoneResults.removeAllViews();if(!report.optBoolean("usable"))return;JSONArray words=report.optJSONArray("words");int count=0;
  for(int i=0;i<words.length()&&count<3;i++){JSONObject word=words.optJSONObject(i);if(!word.optBoolean("flagged")&&words.length()!=1)continue;count++;String target=word.optString("word");int start=word.optInt("start_ms"),end=word.optInt("end_ms");phoneResults.addView(text("练习 "+target+" · /"+word.optString("expected")+"/",18,INK));button(phoneResults,"听 "+target+" 的示范",()->speak(target,.85f),false);button(phoneResults,"回听 "+target+" 附近的录音",()->playSegment(start,end),false);}
  button(phoneResults,"再录一次，练习同一句",()->record(false),true);
 }
 private void playSegment(int start,int end)throws Exception{
  if(busy)throw new IOException("请先停止当前处理");if(take==null||!take.isFile())throw new IOException("本页录音已清除，请重新录制");if(tts!=null)tts.stop();releasePlayer();MediaPlayer current=new MediaPlayer();player=current;current.setDataSource(take.getAbsolutePath());current.prepare();int from=Math.max(0,Math.min(start,current.getDuration()-1)),to=Math.min(end,current.getDuration());current.setOnCompletionListener(p->{if(player==current)releasePlayer();});current.setOnSeekCompleteListener(p->{if(player!=current)return;p.start();main.postDelayed(()->{if(player==current)releasePlayer();},Math.max(100,to-from));});current.seekTo(from);
 }
 private void phoneDownload(Uri uri)throws Exception{
  if(busy)throw new IOException("请先停止当前处理");JourneyPhoneEngine.supported();final JourneyPhoneEngine.Control control=new JourneyPhoneEngine.Control();phoneControl=control;
  JourneyPhoneEngine.Progress progress=(bytes,total)->main.post(()->{if(phoneControl==control&&busy&&status!=null)status.setText((uri==null?"下载":"导入")+"纠音模型："+(bytes*100/total)+"% · "+(bytes/1000000)+" / "+(total/1000000)+" MB");});
  runJob(j->{if(uri==null)JourneyPhoneEngine.download(this,control,progress);else{InputStream in=getContentResolver().openInputStream(uri);if(in==null)throw new IOException("无法打开所选模型文件");JourneyPhoneEngine.importModel(this,in,control,progress);}return "模型已通过完整校验，开源离线纠音已启用。";},result->{phoneControl=null;getSharedPreferences("journey_settings",0).edit().putString("assessment_mode","openpronounce").apply();settings();notice("模型安装完成",result);},"正在准备纠音模型…请留在本页，可随时停止。",1800000);
 }
 private void runJob(Work work,Result result,String label){runJob(work,result,label,120000);}
 private void runJob(Work work,Result result,String label,long timeout){
  if(busy)return;CloudClient.Job task=new CloudClient.Job();busy=true;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);int token=++generation;job=task;status.setText(label);
  jobDeadline=()->{if(generation==token&&busy){stopTasks();if(status!=null)status.setText("处理超时，已取消。可重试或检查模型与网络设置。");}};main.postDelayed(jobDeadline,timeout);
  new Thread(()->{try{String value=JourneyCore.engineCall(()->work.run(task));task.check();post(token,()->{finishJob();safely(()->result.accept(value));});}catch(Exception e){post(token,()->{finishJob();failure(e);status.setText("没有完成："+safeError(e)+"\n可以重试，或前往设置检查服务 / 本地模型。");});}},"journey-work").start();
 }
 private void finishJob(){busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(jobDeadline!=null){main.removeCallbacks(jobDeadline);jobDeadline=null;}job=null;phoneControl=null;}
 private static void writeWav(File file,float[] pcm)throws Exception{try(DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))){int bytes=pcm.length*2;o.writeBytes("RIFF");o.writeInt(Integer.reverseBytes(36+bytes));o.writeBytes("WAVEfmt ");o.writeInt(Integer.reverseBytes(16));o.writeShort(Short.reverseBytes((short)1));o.writeShort(Short.reverseBytes((short)1));o.writeInt(Integer.reverseBytes(16000));o.writeInt(Integer.reverseBytes(32000));o.writeShort(Short.reverseBytes((short)2));o.writeShort(Short.reverseBytes((short)16));o.writeBytes("data");o.writeInt(Integer.reverseBytes(bytes));for(float v:pcm)o.writeShort(Short.reverseBytes((short)Math.max(-32768,Math.min(32767,Math.round(v*32767)))));}}
 private void playTake()throws Exception{
  if(busy)throw new IOException("请先结束录音和处理再回听");if(take==null||!take.isFile())throw new IOException("本页还没有录音，请先录一句");
  playFile(take,1f,()->{if("loop".equals(screen)&&loopRecorded){loopReplayed=true;status.setText("已完整回听。对照示范，检查是否漏词、停顿是否自然；这不是自动发音评测。");updateLoopNext();}});
 }
 private String sampleFor(String text){for(int i=0;i<lessons.length();i++){JSONObject u=lessons.optJSONObject(i);JSONArray sentences=u.optJSONArray("sentences");for(int n=0;n<sentences.length();n++)if(text.equals(sentences.optJSONObject(n).optString("en")))return JourneyCore.sampleKey(u.optString("id"),n);}return null;}
 private File sampleFile(String key,CloudClient.Job task)throws Exception{
  String pack=JourneyCore.samplePack(key);File dir=new File(getCacheDir(),"course-audio-523");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法保存课程音频，请检查剩余空间");File file=new File(dir,key+".mp3");if(file.isFile()&&file.length()>100)return file;
  File temp=File.createTempFile("sample-",".tmp",dir);
  try(ZipInputStream in=new ZipInputStream(getAssets().open("journey/course-audio/"+pack))){ZipEntry e;while((e=in.getNextEntry())!=null){task.check();if(!e.getName().equals(key+".mp3"))continue;try(OutputStream out=new FileOutputStream(temp)){byte[] b=new byte[8192];int count=0,n;while((n=in.read(b))!=-1){task.check();count+=n;if(count>2000000)throw new IOException("课程音频超出大小限制");out.write(b,0,n);}}task.check();if(!temp.renameTo(file))throw new IOException("课程音频保存失败，请重试");return file;}throw new IOException("未找到这句示范，请重新安装完整 APK");}finally{temp.delete();}
 }
 private void playSample(String text,float speed,Runnable completed)throws Exception{
  if(busy)throw new IOException("请先结束当前录音或处理");String key=sampleFor(text);if(key==null)throw new IOException("本句没有内置音频");if(status==null){status=text("",16,MUTED);page.addView(status);}
  releasePlayer();runJob(j->sampleFile(key,j).getAbsolutePath(),path->playFile(new File(path),speed,completed),"正在准备内置示范…");
 }
 private void playFile(File file,float speed,Runnable completed)throws Exception{
  if(tts!=null)tts.stop();releasePlayer();MediaPlayer current=new MediaPlayer();player=current;int token=generation;
  try{current.setDataSource(file.getAbsolutePath());current.setOnPreparedListener(p->{if(player!=current||generation!=token)return;safely(()->{if(speed!=1f)p.setPlaybackParams(new android.media.PlaybackParams().setPitch(1f).setSpeed(speed));p.start();if(status!=null)status.setText("正在播放，可以随时停止。");});});
   current.setOnCompletionListener(p->{if(player!=current||generation!=token)return;releasePlayer();if(status!=null)status.setText("播放完成。");if(completed!=null)safely(()->completed.run());});
   current.setOnErrorListener((p,what,extra)->{if(player==current){releasePlayer();if(file.getParentFile().getName().equals("course-audio-523"))file.delete();if(status!=null)status.setText("音频未能播放，请重试；仍失败请重新安装完整 APK。");}return true;});current.prepareAsync();
  }catch(Exception e){releasePlayer();throw e;}
 }
 private void speak(String text,float speed)throws Exception{
  if(sampleFor(text)!=null){playSample(text,speed,null);return;}
  if(busy)throw new IOException("请先结束录音或处理再播放");if(!ttsReady)throw new IOException("这段文字需系统英语语音，请安装后重开；课程内置示范可直接播放");releasePlayer();tts.setSpeechRate(speed);int max=TextToSpeech.getMaxSpeechInputLength();if(text.length()>max)text=text.substring(0,max);if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"journey")==TextToSpeech.ERROR)throw new IOException("朗读未能启动，请检查系统英语语音");
 }
 private void releasePlayer(){if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}}
 private void deleteTake(){if(take!=null){take.delete();take=null;}}
 private void stopTasks(){generation++;if(phoneControl!=null)phoneControl.cancel();if(job!=null)job.cancel();finishJob();recorder.cancel();if(tts!=null)tts.stop();releasePlayer();}
 private EditText field(LinearLayout box,String label,String value,boolean secret){box.addView(text(label,14,MUTED));EditText e=new EditText(this);e.setTextSize(16);e.setTextColor(INK);e.setSingleLine(true);e.setText(value);e.setHint(secret?"留空保留已保存的密钥":"");if(secret)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);box.addView(e,new LinearLayout.LayoutParams(-1,dp(52)));return e;}
 private void settings(){
  view("settings","把练习方式配置好");SharedPreferences prefs=getSharedPreferences("journey_settings",0);
  LinearLayout diagnostic=card("最近一次错误诊断","只保留最近一次错误的类型和代码位置，不记录错误原文、对话、录音或密钥。可复制这些信息帮助排查；原生崩溃和系统强制结束无法在此捕获。");
  button(diagnostic,"查看最近错误",()->notice("最近错误",getSharedPreferences("journey_diagnostics",0).getString("last","暂无错误记录")),false);
  button(diagnostic,"复制诊断",()->{String value=getSharedPreferences("journey_diagnostics",0).getString("last","");if(value.isEmpty())throw new IOException("暂无错误记录");((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Everyone 诊断", "Everyone "+getPackageManager().getPackageInfo(getPackageName(),0).versionName+"\n"+value));Toast.makeText(this,"诊断已复制",Toast.LENGTH_SHORT).show();},false);
  button(diagnostic,"清除诊断",()->{getSharedPreferences("journey_diagnostics",0).edit().remove("last").apply();Toast.makeText(this,"诊断已清除",Toast.LENGTH_SHORT).show();},false);
  LinearLayout open=card("开源纠音模型",(JourneyPhoneEngine.installed(this)?"模型已安装，可离线纠音。":"模型尚未安装。")+"\n约 357 MB，首次下载需联网；之后录音不上传。支持 Android 7+、64 位 ARM，建议 6 GB 以上内存；不同手机速度待实测。覆盖内置 144 句课程和 20 个单词/短语。下载时请留在本页，离开会停止。");
  status=text("",15,MUTED);open.addView(status);button(open,"下载并安装开源纠音模型",()->phoneDownload(null),true);button(open,"从文件导入纠音模型",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),102),false);button(open,"停止模型下载",()->{stopTasks();status.setText("已停止，未完成的文件不会作为模型使用。");},false);
  button(open,"开源来源、许可证与局限",()->notice("开源纠音说明","OpenPronounce · MIT\nHalleck45/OpenPronounce @ 74bc17ea\nWav2Vec2 音素模型 · Apache-2.0\nfacebook/wav2vec2-lv-60-espeak-cv-ft\nAndroid 版复用模型、规范化和差异提示规则；对齐实现有适配。不能替代老师判断，不评重音/语调/流利度。\n\n"+read(getAssets().open("journey/OPENPRONOUNCE-LICENSE.txt"),10000)),false);
  button(open,"查看模型 Apache-2.0 许可证",()->notice("模型许可证",read(getAssets().open("journey/PHONE-MODEL-LICENSE.txt"),20000)),false);
  LinearLayout mode=card("纠音方式","推荐开源离线纠音：复用 OpenPronounce 的音素模型与比对方法，无需付费 API。它提供疑似差异和练法，可能误报。Azure 为可选的联网评测；识别对照和回听不判断音素。");
  String[] labels={"开源离线纠音 · OpenPronounce","识别对照 · 本地或已配置的转写服务","真实音素评测 · 上传录音至 Azure Speech","仅录音回听 · 无自动分数"};String[] modes={"openpronounce","recognition","azure","manual"};
  RadioGroup options=new RadioGroup(this);int selected=0;String stored=assessmentMode();for(int i=0;i<modes.length;i++){RadioButton b=new RadioButton(this);b.setText(labels[i]);b.setTextSize(16);b.setTextColor(INK);b.setId(200+i);b.setMinHeight(dp(48));options.addView(b);if(stored.equals(modes[i]))selected=i;}options.check(200+selected);mode.addView(options);
  SharedPreferences ap=getSharedPreferences("assessment",0);EditText region=field(mode,"Azure 区域，例如 eastasia",ap.getString("region",""),false),key=field(mode,"Azure Speech 密钥（加密保存）","",true);
  button(mode,"保存纠音设置",()->{String r=region.getText().toString().trim();String k=key.getText().toString().trim();int choice=options.getCheckedRadioButtonId()-200;if(choice==2){if(!r.matches("[a-z0-9-]{3,40}"))throw new IOException("请填写有效的 Azure Speech 区域");if(k.isEmpty()&&KeyVault.read(this,"assessment").trim().isEmpty())throw new IOException("请填写 Azure Speech 密钥");}if(!k.isEmpty())KeyVault.save(this,"assessment",k);ap.edit().putString("region",r).apply();prefs.edit().putString("assessment_mode",modes[choice]).apply();key.setText("");notice("已保存",choice==2?"此后点击课程录音会把该段音频发往你配置的 Azure Speech 服务用于评测。":"纠音练习方式已更新。");},true);
  button(mode,"清除音素评测密钥",()->new AlertDialog.Builder(this).setTitle("清除评测密钥？").setMessage("将切换为录音回听模式，学习记录保留。").setPositiveButton("清除",(d,w)->safely(()->{KeyVault.save(this,"assessment","");prefs.edit().putString("assessment_mode","manual").apply();settings();})).setNegativeButton("取消",null).show(),false);
  LinearLayout engine=card("识别与 AI 对话","本地模式需要相应的英语语音识别与对话模型。云端模式会把录音发送到转写服务，把对话文字发送到聊天服务；仅使用你自己配置的 HTTPS 接口。");
  Switch local=new Switch(this);local.setText("使用本地模型（识别和对话）");local.setTextColor(INK);local.setMinHeight(dp(50));local.setChecked(LocalAI.enabled(this));engine.addView(local);
  button(engine,"保存模型模式",()->{getSharedPreferences("local_ai",0).edit().putBoolean("enabled",local.isChecked()).apply();notice("已保存",local.isChecked()?"识别和对话使用本地模型；开源纠音始终离线，Azure 评测仍需联网。":"识别和对话使用下方配置的云端服务。");},false);
  button(engine,"安装 / 导入 / 管理本地模型",()->startActivity(new Intent(this,LocalModelActivity.class)),true);
  for(String ns:new String[]{"connection","speech"}){
   SharedPreferences p=getSharedPreferences(ns,0);boolean speech=ns.equals("speech");LinearLayout c=card(speech?"云端语音转写":"云端 AI 对话","兼容 OpenAI 格式的 HTTPS 服务。密钥只保存在设备加密存储中。");
   EditText base=field(c,"API 基础地址（通常以 /v1 结尾）",p.getString("base",""),false),model=field(c,"模型名称",p.getString("model",""),false),token=field(c,"API 密钥","",true);
   button(c,"保存此服务",()->{String url=base.getText().toString().trim(),name=model.getText().toString().trim();CloudClient.endpoint(url,speech?"audio/transcriptions":"chat/completions");if(name.isEmpty())throw new IOException("请填写模型名称");String secret=token.getText().toString().trim();if(!secret.isEmpty())KeyVault.save(this,ns,secret);p.edit().putString("base",url).putString("model",name).apply();token.setText("");notice("已保存","服务配置已保存。选择云端模型模式后生效。");},false);
  }
  LinearLayout voice=card("朗读与回放","使用手机已安装的英语文字转语音引擎。若听不到声音，请安装英语语音并检查媒体音量。");Switch auto=new Switch(this);auto.setText("自动朗读完成的 AI 回复");auto.setMinHeight(dp(48));auto.setChecked(prefs.getBoolean("autoplay",false));auto.setOnCheckedChangeListener((b,on)->prefs.edit().putBoolean("autoplay",on).apply());voice.addView(auto);button(voice,"打开系统朗读设置",()->startActivity(new Intent("com.android.settings.TTS_SETTINGS")),false);
  LinearLayout backup=card("学习记录备份","包含本路线的课程进度、上次训练位置、错题和词卡、复习计划及最近对话。录音仅临时回听，离开页面即删除；草稿也会保存并随备份导出；备份不含录音和密钥。原有工作室数据仍用其原有备份入口。");
  button(backup,"导出学习记录",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Everyone-learning-backup.json");startActivityForResult(i,100);},false);
  button(backup,"导入学习记录",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),101),false);
  button("返回首页",this::home);
 }
 @Override protected void onActivityResult(int request,int result,Intent intent){super.onActivityResult(request,result,intent);if(result!=RESULT_OK||intent==null||intent.getData()==null)return;Uri uri=intent.getData();safely(()->{if(request==102){phoneDownload(uri);}else if(request==100){rememberDraft();if(!unsavedDrafts.isEmpty())throw new IOException("有草稿尚未保存，请检查剩余空间后再导出。");try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("无法写入所选文件");out.write(state.export().getBytes("UTF-8"));}notice("已导出","请妥善保管学习记录，其中包含对话文字和未发送的草稿。");}else if(request==101){String imported=read(getContentResolver().openInputStream(uri),10000000);JourneyState.validate(new JSONObject(imported));new AlertDialog.Builder(this).setTitle("恢复这份学习记录？").setMessage("将替换本学习路线的当前进度、错题、词卡、对话与草稿。原有工作室数据和服务密钥不受影响，请先确认已导出需要保留的记录。").setPositiveButton("恢复",(d,w)->safely(()->{state.restore(imported);unsavedDrafts.clear();home();Toast.makeText(this,"学习记录已恢复",Toast.LENGTH_LONG).show();})).setNegativeButton("取消",null).show();}});}
 private static String read(InputStream input,int max)throws Exception{if(input==null)throw new IOException("无法打开文件");try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("文件超过允许大小");out.write(b,0,n);}return out.toString("UTF-8");}}
 @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==91&&status!=null)status.setText(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED?"麦克风已允许，点击开始录音即可。":"未获得麦克风权限。可以继续听读、打字对话，或到系统设置允许麦克风。");}
 @Override protected void onPause(){super.onPause();rememberDraft();boolean wasBusy=busy;stopTasks();deleteTake();if(wasBusy&&status!=null)status.setText("已暂停录音或处理，请重新开始。");}
 @Override protected void onDestroy(){destroyed=true;stopTasks();main.removeCallbacksAndMessages(null);deleteTake();if(tts!=null)tts.shutdown();super.onDestroy();}
 @Override public void onBackPressed(){if("home".equals(screen)){super.onBackPressed();return;}if("word".equals(screen)){words("",20);return;}if(Arrays.asList("practice","listen","loop","conversation").contains(screen)&&lesson!=null)unit();else home();}
}
