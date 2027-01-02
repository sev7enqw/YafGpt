package local.yaf.studio;

import java.io.*;
import java.security.*;
import org.json.*;

public class LedgerChecks {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        File root=new File(args[0]);
        ArtifactLedger ledger=new ArtifactLedger(root,42);
        byte[] source={1,2,3};
        String id=ledger.save("Yaf-abcdef12.png","local",3,MessageDigest.getInstance("SHA-256").digest(source));
        ArtifactLedger resumed=new ArtifactLedger(root,42);
        ArtifactLedger.Open ok=uri->new ByteArrayInputStream(source);
        check(resumed.verify(id,"avatar",ok,()->{}));
        String apk=ledger.save("Yaf-abcdef12.apk","local",3,MessageDigest.getInstance("SHA-256").digest(source));
        check(resumed.verify(apk,"theme_copy",ok,()->{})&&!resumed.verify(id,"theme_copy",ok,()->{}));
        String copy=ledger.save("copy.folder","provider",3,MessageDigest.getInstance("SHA-256").digest(source));
        check(resumed.load(id,"avatar").name.endsWith(".png"));
        check(resumed.verify(copy,"fs_send",ok,()->{})&&resumed.verify(copy,"provider_export",ok,()->{}));
        check(!resumed.verify(copy,"avatar",ok,()->{})&&!resumed.verify(id,"provider_export",ok,()->{}));
        check(!resumed.verify(copy,"fs_send",uri->{throw new SecurityException();},()->{}));
        check(!resumed.verify(copy,"provider_export",uri->new ByteArrayInputStream(new byte[]{2,1,3}),()->{}));
        check(resumed.verify(id,"photo_filter",ok,()->{}));
        check(!new ArtifactLedger(root,43).verify(id,"avatar",ok,()->{}));
        check(!resumed.verify(id,"pdf",ok,()->{}));
        check(!resumed.verify("../"+id,"avatar",ok,()->{}));
        check(!resumed.verify(id,"avatar",uri->null,()->{}));
        check(!resumed.verify(id,"avatar",uri->{throw new SecurityException();},()->{}));
        for(byte[] changed:new byte[][]{{1,2},{1,2,4},{1,2,3,4}})
            check(!resumed.verify(id,"avatar",uri->new ByteArrayInputStream(changed),()->{}));
        try{resumed.verify(id,"avatar",ok,()->{throw new InterruptedException();});throw new AssertionError();}
        catch(InterruptedException expected){}
        JSONArray history=new JSONArray();
        EvidenceChecks.step(history,"outcomes","",true,"");
        history.getJSONObject(0).put("arguments","{kinds:'image:2'}");
        for(int i=0;i<2;i++){
            EvidenceChecks.step(history,"avatar","",true,"");
            history.getJSONObject(history.length()-1).put("output",new JSONObject().put("ok",true).put("receipt",id).toString());
        }
        Delivery valid=new Delivery(history,(key,tool)->resumed.verify(key,tool,ok,()->{}));
        check(!valid.invalidReceipt&&valid.earned("image")==1);
        source[0]=0;
        Delivery lost=new Delivery(history,(key,tool)->resumed.verify(key,tool,ok,()->{}));
        check(lost.invalidReceipt&&lost.earned("image")==0);
        int[] turns={0};
        DeliveryChecks.Loop loop=new DeliveryChecks.Loop(null,(m,h,t)->{
            int turn=turns[0]++;
            if(turn==0)return LoopChecks.call(turn,"outcomes","{kinds:'image'}");
            if(turn==1)return LoopChecks.call(turn,"avatar","{}");
            return AutonomyChecks.answer();
        }){
            String receiptId(){return id;}
            boolean verifyReceipt(String key,String tool)throws InterruptedException{
                return resumed.verify(key,tool,ok,()->{});
            }
        };
        String answer=loop.run("export one image");
        check(loop.status.equals("REVIEW")&&answer.contains("недоступен")&&turns[0]==3);
        history.put(new JSONObject().put("role","user"));
        check(!new Delivery(history,(key,tool)->{throw new AssertionError();}).invalidReceipt);
        System.out.println("PASS ledger: resume, scope, deletion, denial, mutation, length, cancellation, duplicate and goal reset");
    }
}
