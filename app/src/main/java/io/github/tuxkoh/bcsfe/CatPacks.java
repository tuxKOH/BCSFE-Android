package io.github.tuxkoh.bcsfe;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Per-picker presentation. The underlying save and the original names stay untouched. */
final class CatPacks {
    private static final Executor DISK=Executors.newSingleThreadExecutor();
    private static final Executor NETWORK=Executors.newSingleThreadExecutor();
    private static final LruCache<String,Bitmap> CACHE=new LruCache<>(80);
    // One open archive at a time, accessed only by DISK.
    private static ZipFile archive;
    private static final String MIRROR="mirror";
    private final AppCompatActivity activity;
    private final File dir;
    private final SharedPreferences prefs;
    private final CatPackStore pictures,translation;
    private final String[] hosts;
    private final String region;
    private Map<String,String> translated=Collections.emptyMap();
    private boolean icons;
    private int generation;
    private Runnable changed;
    private String[] rows;
    private EditorPages.Page menu;
    private CatPackStore busy;
    private String status;

    CatPacks(AppCompatActivity activity,String region) {
        this.activity=activity;
        this.region=region;
        dir=activity.getNoBackupFilesDir();
        prefs=activity.getSharedPreferences("cat-packs",0);
        pictures=CatPackStore.icons(region);
        translation=CatPackStore.translation(region,activity.getResources().getConfiguration().getLocales().get(0));
        hosts=activity.getResources().getStringArray(R.array.pack_hosts);
    }
    private boolean active(CatPackStore pack) {
        return pack!=null && pack.installed(dir) && prefs.getBoolean(pack.name,true);
    }
    void watch(Runnable refresh) {
        changed=refresh;
        reload();
    }
    private void reload() {
        int current=++generation;
        icons=active(pictures);
        translated=Collections.emptyMap();
        changed.run();
        if (!active(translation)) return;
        DISK.execute(()->{
            try {
                Map<String,String> names=translation.readNames(dir);
                activity.runOnUiThread(()->{
                    if(current!=generation || activity.isDestroyed())return;
                    translated=names;
                    changed.run();
                });
            } catch(IOException error) {
                activity.runOnUiThread(()->toast(R.string.pack_corrupt));
            }
        });
    }
    String display(int id,int form,String original) {
        return translated.getOrDefault(id+"-"+form,original);
    }

    private void draw(TextView view,Bitmap bitmap) {
        Drawable drawable=null;
        if(icons) {
            drawable=bitmap==null ? new ColorDrawable(0) : new BitmapDrawable(activity.getResources(),bitmap);
            float density=activity.getResources().getDisplayMetrics().density;
            drawable.setBounds(0,0,Math.round(52*density),Math.round(40*density));
            view.setCompoundDrawablePadding(Math.round(10*density));
        }
        view.setCompoundDrawablesRelative(drawable,null,null,null);
    }
    void bind(TextView view,int id,int form) {
        String entry=id+"-"+form+".webp";
        String key=region+"/"+entry;
        view.setTag(R.id.catPackBinding,icons?key:null);
        Bitmap hit=icons?CACHE.get(key):null;
        draw(view,hit);
        if(!icons || hit!=null)return;
        int current=generation;
        DISK.execute(()->{
            Bitmap bitmap=CACHE.get(key);
            if(bitmap==null) {
                File file=pictures.file(dir);
                try {
                    if(archive==null || !archive.getName().equals(file.getPath())) {
                        closeArchive();
                        archive=new ZipFile(file);
                    }
                    ZipEntry e=archive.getEntry(entry);
                    if(e==null)return;
                    try(InputStream in=archive.getInputStream(e)) {
                        bitmap=BitmapFactory.decodeStream(in);
                    }
                    if(bitmap==null)return;
                    CACHE.put(key,bitmap);
                } catch(IOException ignored) { return; }
            }
            Bitmap result=bitmap;
            activity.runOnUiThread(()->{
                if(current==generation && key.equals(view.getTag(R.id.catPackBinding))) draw(view,result);
            });
        });
    }
    private static void closeArchive() {
        if(archive!=null) try {archive.close();} catch(IOException ignored) {}
        archive=null;
    }

    void show(EditorPages pages) {
        rows=new String[translation==null?2:3];
        updateRows();
        menu=pages.menu(activity.getString(R.string.pack_title),rows,i->{
            if(i==rows.length-1) {
                new AppDialog(activity).setTitle(R.string.pack_source)
                        .setSingleChoiceItems(hosts,prefs.getInt(MIRROR,0),(dialog,index)->{
                            prefs.edit().putInt(MIRROR,index).apply();
                            updateRows();
                            dialog.dismiss();
                        }).setNegativeButton(R.string.close,null).show();
            } else manage(i==0?pictures:translation);
        });
    }
    private void updateRows() {
        rows[0]=label(pictures);
        if(translation!=null)rows[1]=label(translation);
        rows[rows.length-1]=activity.getString(R.string.pack_source)+" · "+hosts[prefs.getInt(MIRROR,0)];
        if(menu!=null)menu.refresh();
    }
    private String title(CatPackStore pack) {
        if(pack==pictures) return activity.getString(R.string.pack_icons,region.toUpperCase(java.util.Locale.ROOT));
        int language=switch(pack.name) {
            case "names-zh.tsv" -> R.string.pack_zh;
            case "names-hant.tsv" -> R.string.pack_hant;
            case "names-ja.tsv" -> R.string.pack_ja;
            case "names-ko.tsv" -> R.string.pack_ko;
            default -> R.string.pack_en;
        };
        return activity.getString(R.string.pack_names,activity.getString(language));
    }
    private String label(CatPackStore pack) {
        String state=busy==pack?status:activity.getString(!pack.installed(dir)?R.string.pack_download:
                active(pack)?R.string.pack_on:R.string.pack_off);
        return title(pack)+"\n"+android.text.format.Formatter.formatShortFileSize(activity,pack.size)+" · "+state;
    }
    private void toast(int message) {
        if(!activity.isDestroyed()) Toast.makeText(activity,message,Toast.LENGTH_LONG).show();
    }
    private void manage(CatPackStore pack) {
        if(busy!=null){toast(R.string.pack_busy);return;}
        boolean installed=pack.installed(dir);
        AppDialog dialog=new AppDialog(activity);
        dialog.setTitle(title(pack)).setMessage(pack==pictures?R.string.pack_icons_info:R.string.pack_names_info)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(!installed?R.string.pack_download:active(pack)?R.string.pack_disable:R.string.pack_enable,
                        (d,i)->{
                            if(!installed) download(pack);
                            else setActive(pack,!active(pack));
                        });
        if(installed)dialog.setNeutralButton(R.string.pack_remove,(d,i)->{
            if(!pack.file(dir).delete()){toast(R.string.pack_delete_failed);return;}
            setActive(pack,false);
        });
        dialog.show();
    }
    private void setActive(CatPackStore pack,boolean enabled) {
        prefs.edit().putBoolean(pack.name,enabled).apply();
        if(pack==pictures) DISK.execute(()->{closeArchive();CACHE.evictAll();});
        updateRows();
        reload();
    }
    private void download(CatPackStore pack) {
        busy=pack;
        status=activity.getString(R.string.pack_busy);
        updateRows();
        int host=prefs.getInt(MIRROR,0);
        NETWORK.execute(()->{
            try {
                pack.download(dir,host,(source,percent)->activity.runOnUiThread(()->{
                    status=hosts[source+1]+" · "+percent+"%";
                    updateRows();
                }));
                activity.runOnUiThread(()->{
                    busy=null;
                    setActive(pack,true);
                    toast(R.string.pack_success);
                });
            } catch(IOException failure) {
                activity.runOnUiThread(()->{
                    busy=null;
                    updateRows();
                    toast(R.string.pack_failed);
                });
            }
        });
    }
}
