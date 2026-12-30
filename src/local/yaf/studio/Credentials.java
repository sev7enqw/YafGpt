package local.yaf.studio;

import android.content.SharedPreferences;
import android.net.Uri;
import android.security.keystore.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import org.json.JSONObject;

final class Credentials {
    static final String ALIAS="StudioOAuth";
    private static SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return g.generateKey();
    }
    static synchronized void save(SharedPreferences prefs,JSONObject token,String client,String sub)throws Exception{
        Cloud.need("Bearer".equalsIgnoreCase(token.getString("token_type"))&&token.getLong("expires_in")>0);
        Cloud.need(Arrays.asList(token.getString("scope").split(" ")).contains("chatgpt.tokens.use.direct"));
        Cloud.need(!token.getString("access_token").isEmpty());
        token.put("expires",System.currentTimeMillis()+1000L*token.getLong("expires_in"));
        token.put("client",client).put("sub",sub);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key());
        String value=Cloud.enc(cipher.getIV())+"."+Cloud.enc(cipher.doFinal(token.toString().getBytes(StandardCharsets.UTF_8)));
        Cloud.need(prefs.edit().putString("client",client).putString("sub",sub).putString("oauth",value).commit());
    }
    static synchronized String access(SharedPreferences prefs)throws Exception{
        if(!prefs.contains("oauth"))throw new Cloud.Issue("Сначала войди через ChatGPT.");
        String[] parts=prefs.getString("oauth","").split("\\.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Cloud.dec(parts[0])));
        JSONObject token=new JSONObject(new String(cipher.doFinal(Cloud.dec(parts[1])),StandardCharsets.UTF_8));
        if(token.getLong("expires")<System.currentTimeMillis()+30000){
            if(token.optString("refresh_token").isEmpty())throw new Cloud.Issue("Войди повторно.");
            String client=token.getString("client");
            String form=new Uri.Builder().appendQueryParameter("grant_type","refresh_token")
                .appendQueryParameter("client_id",client).appendQueryParameter("resource",Cloud.API)
                .appendQueryParameter("refresh_token",token.getString("refresh_token")).build().getEncodedQuery();
            JSONObject next;
            try{next=Cloud.json(Cloud.AUTH+"/api/accounts/oauth/token",form,null,true);}
            catch(Cloud.Issue ex){
                if(ex.getMessage().contains("HTTP 400")||ex.getMessage().contains("HTTP 401"))prefs.edit().remove("oauth").commit();
                throw ex;
            }
            Cloud.need(!next.getString("refresh_token").isEmpty());
            if(!next.has("scope"))next.put("scope",token.getString("scope"));
            save(prefs,next,client,token.getString("sub"));
            token=next;
        }
        return token.getString("access_token");
    }
}
