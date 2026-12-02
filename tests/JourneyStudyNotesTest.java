import org.json.JSONObject;
import org.openenglish.reader.JourneyCore;
import org.openenglish.reader.JourneyState;

public final class JourneyStudyNotesTest {
 private static void expect(boolean condition,String what){
  if(!condition)throw new AssertionError(what);
 }
 private interface Operation{void run()throws Exception;}
 private static void reject(Operation operation)throws Exception{
  try{operation.run();}catch(Exception expected){return;}
  throw new AssertionError("Invalid operation accepted");
 }
 public static void main(String[] args)throws Exception{
  long now=1_000_000L;
  JourneyTest.Memory memory=new JourneyTest.Memory();
  JourneyState state=new JourneyState(memory);
  String oldBackup=state.export();
  state.missedListening("u01",1,false,now);
  state.missedListening("u01",1,false,now+1);
  state.practice("u01",1,"",false);
  state.recall("u01_1",false,now+2);
  expect(state.mistakeKeys(false).size()==1,"same sentence is grouped");
  expect(state.mistake("u01_1").getInt("listen")==2&&state.mistake("u01_1").getInt("speak")==1,"failure categories are separate");
  state.markMistakeMastered("u01_1",true);
  expect(state.mistakeKeys(true).size()==1&&state.mistakeKeys(false).isEmpty(),"mastered can be filtered");
  state.missedListening("u01",1,false,now+3);
  expect(state.mistakeKeys(true).isEmpty()&&state.mistake("u01_1").getInt("listen")==3,"new miss reopens the same error");
  state.loopAdvance("u01",1,0);
  state.loopAdvance("u01",1,1);
  state.missedListening("u01",1,true,now+4);
  expect(state.loopStage("u01",1)==0,"blind listening mistake and restart are saved together");
  String key=state.saveWord(null,"I’m   here","我到了","u01_1",now);
  expect(key.equals("i'm here"),"normalize case, spacing and apostrophe");
  reject(()->state.saveWord(null,"i'm here","other","",now));
  expect(state.words("到了").size()==1&&state.words("distant").isEmpty(),"search matches meanings");
  state.reviewWord(key,true,now);
  long due=state.word(key).due;
  expect(due==now+JourneyCore.DAY,"remembered card gets one day");
  state.reviewWord(key,true,now+1);
  expect(state.word(key).due==due&&state.word(key).stage==1,"early review doesn't advance");
  state.reviewWord(key,false,now+5);
  expect(state.word(key).due==now+5+600_000L,"forgotten card returns after ten minutes");
  String renamed=state.saveWord(key,"I am here","我到了","u01_1",now+7);
  expect(state.word(key)==null&&state.word(renamed).due==now+5+600_000L,"edit preserves scheduling");
  JourneyState reloaded=new JourneyState(memory);
  expect(reloaded.word(renamed).source.equals("u01_1")&&reloaded.mistakeKeys(false).size()==1,"survives restart");
  JourneyState restored=new JourneyState(new JourneyTest.Memory());
  restored.restore(reloaded.export());
  expect(restored.word(renamed)!=null&&restored.mistake("u01_1").getInt("speak")==1,"backup round trip keeps notes");
  JSONObject malformed=new JSONObject(restored.export());
  malformed.getJSONObject("words").getJSONObject(renamed).put("source","u99_0");
  reject(()->restored.restore(malformed.toString()));
  expect(restored.word(renamed).source.equals("u01_1"),"invalid source cannot replace healthy backup");
  restored.removeWord(renamed);
  expect(restored.words("").isEmpty()&&restored.mistakeKeys(false).size()==1,"delete card leaves its mistake alone");
  restored.restore(oldBackup);
  expect(restored.words("").isEmpty()&&restored.mistakeKeys(false).isEmpty(),"older backup remains valid");
  JourneyTest.FailingMemory failingMemory=new JourneyTest.FailingMemory();
  JourneyState failing=new JourneyState(failingMemory);
  failing.practice("u01",1,"",false);
  JourneyTest.rejectedSave(failingMemory,failing,()->failing.recall("u01_1",false,now));
  expect(failing.mistakeKeys(false).isEmpty(),"failed commit cannot create a phantom mistake");
  System.out.println("Study notes checks passed");
 }
}
