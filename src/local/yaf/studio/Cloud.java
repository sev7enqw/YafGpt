package local.yaf.studio;
import android.content.*;
import android.net.Uri;
import java.net.*;
import java.util.*;
import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.spec.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
class Cloud {
 static final String AUTH="https://auth.openai.com", API="https://api.openai.com/v1";
 static volatile String token="",bot="";
 static String enc(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 static byte[] dec(String s){return Base64.getUrlDecoder().decode(s);}
 static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return enc(b);}
 static class Issue extends IOException{Issue(String s){super(s);}}
 static void need(boolean b)throws Issue{if(!b)throw new Issue("Не прошла проверка ответа или разрешения.");}
 static BufferedReader open(String url,String body,String auth,boolean form)throws Exception{
 HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
 c.setConnectTimeout(12000);c.setReadTimeout(90000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
 if(url.endsWith("/responses"))c.setRequestProperty("Accept","text/event-stream");
 if(auth!=null)c.setRequestProperty("Authorization","Bearer "+auth);
 if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type",form?"application/x-www-form-urlencoded":"application/json");
 byte[] bytes=body.getBytes("UTF-8");c.setFixedLengthStreamingMode(bytes.length);try(OutputStream o=c.getOutputStream()){o.write(bytes);}}
 int status=c.getResponseCode();if(status/100!=2){
 String detail="";
 try(InputStream stream=c.getErrorStream()){
 if(stream!=null){
 ByteArrayOutputStream buf=new ByteArrayOutputStream();byte[] part=new byte[2048];int count;
 while(buf.size()<32768&&(count=stream.read(part))>0)buf.write(part,0,count);
 detail=Requests.problem(new JSONObject(buf.toString("UTF-8")));
 }}catch(Exception ignore){}finally{c.disconnect();}
 throw new Issue(Requests.stage(url)+" • HTTP "+status+detail+(status==401?" • войди повторно":""));
 }
 return new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
 }
 static JSONObject json(String url,String body,String auth,boolean form)throws Exception{
 try(BufferedReader r=open(url,body,auth,form)){StringBuilder b=new StringBuilder();String l;
 while((l=r.readLine())!=null){b.append(l);need(b.length()<4000000);}return new JSONObject(b.toString());}
 }
 static String verify(String jwt,String client,String nonce)throws Exception{
 String[] parts=jwt.split("\\.");need(parts.length==3);
 JSONObject header=new JSONObject(new String(dec(parts[0]),"UTF-8"));need("RS256".equals(header.getString("alg")));
 JSONArray keys=json(AUTH+"/.well-known/jwks.json",null,null,false).getJSONArray("keys");
 boolean good=false;
 for(int i=0;i<keys.length();i++){
 JSONObject k=keys.getJSONObject(i);
 if(!header.getString("kid").equals(k.optString("kid"))||!"RSA".equals(k.optString("kty")))continue;
 PublicKey pk=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1,dec(k.getString("n"))),new BigInteger(1,dec(k.getString("e")))));
 Signature sig=Signature.getInstance("SHA256withRSA");sig.initVerify(pk);sig.update((parts[0]+"."+parts[1]).getBytes("US-ASCII"));good=sig.verify(dec(parts[2]));if(good)break;
 }
 need(good);JSONObject p=new JSONObject(new String(dec(parts[1]),"UTF-8"));
 long t=System.currentTimeMillis()/1000;JSONArray aud=p.optJSONArray("aud");
 boolean ok=client.equals(p.optString("aud"));
 if(aud!=null)for(int i=0;i<aud.length();i++)if(client.equals(aud.optString(i)))ok=aud.length()==1||client.equals(p.optString("azp"));
 need(ok&&AUTH.equals(p.getString("iss"))&&nonce.equals(p.getString("nonce"))&&p.getLong("exp")>t&&p.getLong("iat")<=t+60&&p.optLong("nbf",0)<=t+60&&!p.getString("sub").isEmpty());
 return p.getString("sub");
 }
 static void login(Engine ctx)throws Exception{
 SharedPreferences p=ctx.prefs;
 String host=p.getString("host","urn:uuid:"+UUID.randomUUID()),old=p.getString("client","");
 p.edit().putString("host",host).apply();
 String state=random(),nonce=random(),verifier=random();
 try(ServerSocket server=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
 server.setSoTimeout(1000);
 String redirect="http://127.0.0.1:"+server.getLocalPort()+"/auth/callback";
 Uri.Builder q=Uri.parse(AUTH+"/api/accounts/authorize").buildUpon();
 q.appendQueryParameter("client_id",old.isEmpty()?"dynamic_agent_client":old);
 if(old.isEmpty())q.appendQueryParameter("agent_name_hint","YafGpt Studio");
 q.appendQueryParameter("ext_agent_host_id",host).appendQueryParameter("response_type","code").appendQueryParameter("redirect_uri",redirect)
 .appendQueryParameter("scope","openid profile email offline_access resource.invoke chatgpt.tokens.use.direct")
 .appendQueryParameter("resource",API).appendQueryParameter("state",state).appendQueryParameter("nonce",nonce)
 .appendQueryParameter("code_challenge_method","S256").appendQueryParameter("code_challenge",enc(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII"))));
 ctx.startActivity(new Intent(Intent.ACTION_VIEW,q.build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
 long end=android.os.SystemClock.elapsedRealtime()+300000;
 while(android.os.SystemClock.elapsedRealtime()<end){
 ctx.guard();
 String code,client;
 try(Socket s=server.accept()){
 s.setSoTimeout(2500);BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),"US-ASCII"));
 String first=r.readLine();if(first==null||!first.startsWith("GET /auth/callback?"))continue;
 Uri u=Uri.parse(first.split(" ")[1]);if(!Collections.singletonList(state).equals(u.getQueryParameters("state")))continue;
 client=u.getQueryParameter("client_id");if(client==null)client=old;
 code=u.getQueryParameter("code");
 s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nConnection: close\r\n\r\nReturn to YafGpt Studio.".getBytes("US-ASCII"));
 need(code!=null&&u.getQueryParameters("code").size()==1&&!client.isEmpty()&&!client.equals("dynamic_agent_client")&&(old.isEmpty()||client.equals(old))&&u.getQueryParameter("error")==null);
 }catch(SocketTimeoutException timeout){continue;}
 String form=new Uri.Builder().appendQueryParameter("grant_type","authorization_code").appendQueryParameter("code",code).appendQueryParameter("client_id",client).appendQueryParameter("code_verifier",verifier).appendQueryParameter("resource",API).appendQueryParameter("redirect_uri",redirect).build().getEncodedQuery();
 JSONObject data=json(AUTH+"/api/accounts/oauth/token",form,null,true);
 String sub=verify(data.getString("id_token"),client,nonce);
 need(sub.equals(p.getString("sub",sub))&&Arrays.asList(data.getString("scope").split(" ")).contains("chatgpt.tokens.use.direct"));
 ctx.guard();p.edit().putString("client",client).putString("sub",sub).apply();token=data.getString("access_token");return;
 }
 throw new Issue("Время входа истекло.");
 }}
 static String ask(String prompt,String model)throws Exception{
 String key=token;if(key.isEmpty())throw new Issue("Сначала войди через ChatGPT.");
 JSONObject catalog=json(API+"/models",null,key,false);
 JSONArray models=catalog.has("data")?catalog.getJSONArray("data"):catalog.getJSONArray("models");
 boolean found=false;for(int i=0;i<models.length();i++){JSONObject m=models.getJSONObject(i);if(model.equals(m.optString("id"))||model.equals(m.optString("slug"))&&"list".equals(m.optString("visibility")))found=true;}
 if(!found)throw new Issue("Эта модель недоступна на аккаунте. Выбери другую.");
 JSONObject body=Requests.body(model,prompt,"Ты помощник Android. Ответь по-русски. Если нужна информация, начни с ASK и пробела. Для цепочки из 2–6 операций записи верни /plan на первой строке и по команде на последующих строках без Markdown. Для ссылки на файл предыдущего шага используй $prev. Для одной операции выдай команду: /list для имён файлов, /find фрагмент для поиска имён, /copy точное имя, /jpg имя для сжатия изображения, /mute имя для видео без звука, /zip имя1|имя2, /note текст для создания заметки, /status. Для явного открытия приложения выдай /open Название. Для галереи выдай /open Галерея. Открытие видно на экране и подтверждается пользователем. Для объединения совместимых видео без звука команда /join имя1|имя2. Не выдавай /screen как автоматическую команду. Ты не получаешь содержимое экрана, не придумывай имена. Не утверждай, что действие выполнено. Если недоступно, объясни.");
 try(BufferedReader r=open(API+"/responses",body.toString(),key,false)){
 String line;StringBuilder text=new StringBuilder();
 while((line=r.readLine())!=null){
 if(Thread.interrupted())throw new InterruptedException();
 if(!line.startsWith("data:")||line.contains("[DONE]")&&line.length()<16)continue;
 JSONObject e=new JSONObject(line.substring(5).trim());String type=e.optString("type");
 if(type.equals("response.output_text.delta"))text.append(e.optString("delta"));
 if(type.equals("response.completed")){
 JSONObject res=e.getJSONObject("response");String actual=res.getString("model");need(model.equals(actual)||actual.startsWith(model+"-20"));
 if(text.length()==0){JSONArray rows=res.getJSONArray("output");for(int i=0;i<rows.length();i++){JSONArray a=rows.getJSONObject(i).optJSONArray("content");if(a!=null)for(int j=0;j<a.length();j++)if("output_text".equals(a.getJSONObject(j).optString("type")))text.append(a.getJSONObject(j).optString("text"));}}
 need(text.length()>0);return text.toString().trim();}
 if(type.matches("response.failed|error|response.incomplete"))throw new Issue("Запрос ИИ • "+type+Requests.problem(e));
 }}
 throw new Issue("Поток прервался до завершения.");
 }
}
