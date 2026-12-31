package io.github.tuxkoh.bcsfe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Pinned data only. No game or account information is sent to a mirror. */
final class CatPackStore {
    static final String REV = "c40dec4753fae5de268473d6c964aff302354cf9";
    private static final String REPO = "tuxKOH/BCSFE-packs";
    private static final String RAW = "https://raw.githubusercontent.com/"+REPO+"/"+REV+"/";
    private static final String[] HOSTS = {
        "https://cdn.jsdelivr.net/gh/"+REPO+"@"+REV+"/",
        "https://gh-proxy.com/"+RAW,
        RAW,
        "https://fastly.jsdelivr.net/gh/"+REPO+"@"+REV+"/"
    };
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(9,TimeUnit.SECONDS)
            .callTimeout(75,TimeUnit.SECONDS).followSslRedirects(false).build();
    private static final Map<String,CatPackStore> FILES = new HashMap<>();
    static {
        register("icons-en.zip",7171774,"82bfe0e10728a3684bc0075c57477e1ebecb3c11b3f4f8bc81908e9b9957a973");
        register("icons-jp.zip",7887234,"b7d55f0721a9cd12036b8f7fbf78b260166b9956a3fbb244df6802d4f2a080fa");
        register("icons-kr.zip",7296854,"a0905cec33a61d9131cd0ab0677cad56159993c8c7f99c3518b37d2c3e64824c");
        register("icons-tw.zip",7423686,"17a7ed26228213a8b8224d9815ff9ec12009fdf4c73c8e675b8a584e7cff1902");
        register("names-en.tsv",45297,"c2592a1ad87ce1ab9148c4bbcb22e3403eae4c28eabe1295e99b16383bc24695");
        register("names-hant.tsv",48884,"f6fcd1cca550b358f2a2c243c6976266be3d89ab5b559f23cc18cb877f9115fe");
        register("names-ja.tsv",61126,"1ad88b7d1b41c319af56be939f377ccc659a1bae20e515c04d07ad1d9e2137cf");
        register("names-ko.tsv",58813,"7f7bc49754e408222d38455f954c365f4372fd5b3ff64a420dc41c818838b830");
        register("names-zh.tsv",48884,"cbfc1f35ee0450fa86aaecff20af7f81ec886a6c68a6ea5c246d41522c076aa9");
    }
    final String name;
    final int size;
    private final byte[] digest;
    private CatPackStore(String name,int size,String hash) {
        this.name=name;
        this.size=size;
        digest=new byte[32];
        for(int i=0;i<32;i++) digest[i]=(byte)Integer.parseInt(hash.substring(2*i,2*i+2),16);
    }
    private static void register(String name,int size,String hash) {
        FILES.put(name,new CatPackStore(name,size,hash));
    }
    static CatPackStore icons(String region) { return FILES.get("icons-"+region+".zip"); }
    static CatPackStore translation(String region,Locale locale) {
        String lang=locale.getLanguage();
        if ("zh".equals(lang)) {
            String script=locale.getScript();
            boolean traditional="Hant".equals(script) || (script.isEmpty() &&
                    Arrays.asList("TW","HK","MO").contains(locale.getCountry()));
            lang=traditional?"hant":"zh";
        } else if (!"ja".equals(lang) && !"ko".equals(lang)) lang="en";
        String source=switch(region) {
            case "jp" -> "ja";
            case "kr" -> "ko";
            case "tw" -> "hant";
            default -> "en";
        };
        return source.equals(lang)?null:FILES.get("names-"+lang+".tsv");
    }

    File file(File dir) { return new File(dir,name); }
    boolean installed(File dir) { return file(dir).length()==size; }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    interface Progress { void update(int host,int percent); }

    void download(File dir,int preferred,Progress progress) throws IOException {
        IOException last=null;
        for(int attempt=0;attempt<(preferred==0?HOSTS.length:1);attempt++) {
            int host=preferred==0?attempt:preferred-1;
            progress.update(host,0);
            Request request=new Request.Builder().url(HOSTS[host]+name).build();
            try(Response response=CLIENT.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body()==null) throw new IOException();
                install(dir,response.body().byteStream(),host,progress);
                return;
            } catch(IOException e) { last=e; }
        }
        throw last;
    }

    void install(File dir,InputStream stream,int host,Progress progress) throws IOException {
        File tmp=File.createTempFile("pack-",".part",dir);
        try {
            MessageDigest md=sha256();
            int count=0,percent=0;
            byte[] buf=new byte[32768];
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))) {
                int n;
                while ((n=stream.read(buf))!=-1) {
                    count+=n;
                    if(count>size) throw new IOException();
                    md.update(buf,0,n);
                    out.write(buf,0,n);
                    if(count*100/size!=percent) {
                        percent=count*100/size;
                        progress.update(host,percent);
                    }
                }
            }
            if(count!=size || !MessageDigest.isEqual(md.digest(),digest)) throw new IOException();
            Files.move(tmp.toPath(),file(dir).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { tmp.delete(); }
    }
    Map<String,String> readNames(File dir) throws IOException {
        byte[] bytes=Files.readAllBytes(file(dir).toPath());
        if(!MessageDigest.isEqual(sha256().digest(bytes),digest)) throw new IOException();
        Map<String,String> names=new HashMap<>();
        for(String row:new String(bytes,StandardCharsets.UTF_8).split("\n")) {
            int tab=row.indexOf('\t');
            if(tab>0) names.put(row.substring(0,tab),row.substring(tab+1));
        }
        return names;
    }
}
