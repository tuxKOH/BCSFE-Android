package io.github.tuxkoh.bcsfe;

import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.AdapterView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.button.MaterialButton;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.text.DateFormat;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import org.json.JSONArray;
import org.json.JSONObject;
import io.github.tuxkoh.bcsfe.core.SaveDocument;

public final class MainActivity extends AppCompatActivity {
    /** Retained for local differential tests; disabled in distributed builds. */
    private static final boolean LOCAL_API_ENABLED = false;
    /** Dismissal lasts for this process, including Activity/locale recreation. */
    private static boolean coffeeNoticeDismissed;
    private String incompleteTailWarningKey;
    private SaveDocument rankTrackedDocument;
    private UserRankIncreaseTracker rankIncreaseTracker;
    private boolean rankIncreasePromptPending;
    private FrameLayout content;
    private TextView title;
    private byte[] workingCopy;
    private SaveDocument document;
    private String openedName;
    private Screen screen = Screen.HOME;
    private EditorPages pages;
    private Runnable classicCategoryBack;
    private SessionStore sessionStore;
    private String accountPassword;
    private String sessionId;
    private String unsupportedWarningKey;
    private View sessionPanel;
    private View sessionScrim;
    private ListView sessionList;
    private Screen screenBeforeAbout = Screen.HOME;
    private final ExecutorService networkExecutor=Executors.newSingleThreadExecutor();
    private final ExecutorService seedExecutor=Executors.newSingleThreadExecutor();
    private boolean seedRequestInFlight;
    private AlertDialog seedProgressDialog;
    /** Seed license is kept only in memory for the active wizard. */
    private String activeSeedLicenseKey;
    private boolean rootWriteInProgress;
    private boolean rootReadInProgress;
    private boolean newSaveInProgress;
    private boolean regionConversionInProgress;
    private volatile boolean rootAvailable;
    private boolean rootCheckRunning;
    private View rootLoadButton;
    private String rootWritePackage;
    private boolean errorReportShowing;
    private int activeFeatureId=-1;
    private final Object apiDocumentLock = new Object();
    private LocalApiServer localApiServer;
    private byte[] apiInitialCopy;
    private enum Screen { HOME, EDITOR, ABOUT }
    private static final int[][] FEATURE_RANGES={{0,4},{4,12},{12,16},{16,23},{23,26},{26,28},{28,29},{29,31},{31,35}};

    private final ActivityResultLauncher<String[]> openDocument = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::loadDocument);
    private final ActivityResultLauncher<String> createDocument = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), this::writeDocument);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        pages = new EditorPages(this, this::showFieldError);
        content = findViewById(R.id.content);
        View coffeeNotice=findViewById(R.id.coffeeNotice);
        coffeeNotice.setVisibility(coffeeNoticeDismissed?View.GONE:View.VISIBLE);
        findViewById(R.id.coffeeNoticeClose).setOnClickListener(v->{
            coffeeNoticeDismissed=true;
            coffeeNotice.setVisibility(View.GONE);
        });
        sessionStore = new SessionStore(getFilesDir());
        title = findViewById(R.id.title);
        sessionPanel=findViewById(R.id.sessionPanel);sessionScrim=findViewById(R.id.sessionScrim);sessionList=findViewById(R.id.sessionList);
        findViewById(R.id.sessionToggle).setOnClickListener(v->toggleSessions());
        findViewById(R.id.sessionCloseButton).setOnClickListener(v->hideSessions());
        sessionScrim.setOnClickListener(v->hideSessions());
        findViewById(R.id.sessionImportButton).setOnClickListener(v->startNewSession());
        configureSessionList();
        findViewById(R.id.aboutButton).setOnClickListener(v -> showAbout());
        if (!handleSharedIntent(getIntent())&&!handleViewIntent(getIntent())&&!restoreSession()) showHome();
        if(state==null)checkForUpdates();
        if (LOCAL_API_ENABLED) {
            localApiServer = new LocalApiServer(LocalApiServer.DEFAULT_PORT, this::handleLocalApi);
            localApiServer.start();
        }
    }

    private void checkForUpdates(){
        Executors.newSingleThreadExecutor().execute(()->{try{UpdateChecker.Result release=UpdateChecker.latest(BuildConfig.VERSION_NAME);if(release!=null)runOnUiThread(()->showUpdateAvailable(release));}catch(Exception ignored){}});
    }
    private void showUpdateAvailable(UpdateChecker.Result release){
        if(isFinishing()||isDestroyed())return;
        String notes=release.body==null?"":release.body.trim();
        if(notes.isEmpty())notes=getString(R.string.update_notes_unavailable);
        if(notes.length()>6000)notes=notes.substring(0,6000)+"\n…";
        io.noties.markwon.Markwon markdown = io.noties.markwon.Markwon.builder(this)
                .usePlugin(new io.noties.markwon.AbstractMarkwonPlugin() {
                    @Override public void configureConfiguration(io.noties.markwon.MarkwonConfiguration.Builder builder) {
                        builder.linkResolver((view,link)->{
                            Uri uri=Uri.parse(link);
                            if(!"https".equalsIgnoreCase(uri.getScheme())&&!"http".equalsIgnoreCase(uri.getScheme()))return;
                            try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}
                            catch(ActivityNotFoundException error){Toast.makeText(MainActivity.this,R.string.open_release_failed,Toast.LENGTH_LONG).show();}
                        });
                    }
                }).build();
        android.text.SpannableStringBuilder message = new android.text.SpannableStringBuilder(
                getString(R.string.update_available_message,BuildConfig.VERSION_NAME,release.version,""));
        message.append(markdown.toMarkdown(notes));
        AlertDialog update = new AppDialog(this).setTitle(R.string.update_available).setMessage(message).setNegativeButton(R.string.close,null).setPositiveButton(R.string.view_release,(dialog,which)->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(release.pageUrl)));}catch(Exception error){Toast.makeText(this,R.string.open_release_failed,Toast.LENGTH_LONG).show();}}).show();
        TextView updateMessage=update.findViewById(android.R.id.message);
        if(updateMessage!=null)updateMessage.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(!handleSharedIntent(intent))handleViewIntent(intent);}

    private void showHome() {
        screen = Screen.HOME;
        title.setText(R.string.app_name);
        View view = inflate(R.layout.screen_home);
        view.findViewById(R.id.openButton).setOnClickListener(v -> openDocument.launch(new String[]{"*/*"}));
        view.findViewById(R.id.receiveButton).setOnClickListener(v -> receiveTransfer());
        view.findViewById(R.id.receiveButton).post(()->TransferHelp.showIntro(this,view.findViewById(R.id.receiveButton)));
        view.findViewById(R.id.createSaveButton).setOnClickListener(v -> chooseNewSaveRegion());
        rootLoadButton = view.findViewById(R.id.rootLoadButton);
        updateRootButton(rootLoadButton);
        rootLoadButton.setOnClickListener(v -> { if (rootAvailable) chooseLocalSave(); else Toast.makeText(this, R.string.root_not_detected, Toast.LENGTH_SHORT).show(); });
        checkRootAccess();
        var categories = (android.widget.LinearLayout) view.findViewById(R.id.categories);
        for (String category : getResources().getStringArray(R.array.category_names)) {
            TextView row = new TextView(this);
            row.setText(category);
            row.setTextSize(16);
            row.setTextColor(getColor(R.color.ink));
            row.setBackgroundResource(R.drawable.panel);
            row.setPadding(dp(16), dp(15), dp(16), dp(15));
            var params = new android.widget.LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(8);
            categories.addView(row, params);
            row.setAlpha(0f); row.setTranslationY(dp(8));
            row.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(categories.getChildCount() * 28L, 220L)).setDuration(240).start();
        }
    }

    private void updateRootButton(View button) {
        if (button == null) return;
        // Keep it clickable when root is missing so the user gets the
        // explicit diagnostic instead of a silent disabled control.
        button.setEnabled(true);
        button.setAlpha(rootAvailable ? 1f : 0.55f);
    }

    private void checkRootAccess() {
        if (rootCheckRunning) return;
        rootCheckRunning = true;
        Executors.newSingleThreadExecutor().execute(() -> {
            boolean available = RootAccess.isAvailable();
            runOnUiThread(() -> {
                rootCheckRunning = false;
                rootAvailable = available;
                updateRootButton(rootLoadButton);
            });
        });
    }

    private void chooseNewSaveRegion() {
        if(newSaveInProgress)return;
        String[] regions=getResources().getStringArray(R.array.transfer_regions);
        new AppDialog(this).setTitle(R.string.choose_new_save_region).setItems(regions,(dialog,index)->createNewSave(SaveDocument.Region.values()[index],regions[index])).setNegativeButton(R.string.close,null).show();
    }

    private void createNewSave(SaveDocument.Region region,String regionName) {
        if(newSaveInProgress)return;
        newSaveInProgress=true;
        Toast.makeText(this,R.string.creating_new_save,Toast.LENGTH_LONG).show();
        networkExecutor.execute(()->{
            try(InputStream input=getAssets().open("new_saves/"+region.code()+".save")){
                SaveDocument replacement=SaveDocument.fromNewSaveTemplate(io.github.tuxkoh.bcsfe.core.IoStreams.readAll(input));
                TransferClient.AccountResult account=TransferClient.createNewAccount(replacement);
                byte[] data=replacement.toBytes();
                runOnUiThread(()->{
                    if(!activityActive())return;
                    try{
                        String name=getString(R.string.new_save_session_name,regionName);
                        SessionStore.Session session=sessionStore.create(data,name,account.password);
                        sessionId=session.id;document=replacement;workingCopy=data;openedName=name;accountPassword=account.password;
                        showEditor();refreshSessionList();
                    }catch(Exception error){logNetworkFailure("new-save-open",error);Toast.makeText(this,R.string.create_new_save_failed,Toast.LENGTH_LONG).show();}
                    finally{newSaveInProgress=false;}
                });
            }catch(Exception error){
                logNetworkFailure("new-save",error);
                runOnUiThread(()->{if(activityActive())Toast.makeText(this,R.string.create_new_save_failed,Toast.LENGTH_LONG).show();newSaveInProgress=false;});
            }
        });
    }

    private void loadDocument(Uri uri) {
        if (uri == null) return;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("No stream");
            openImportedBytes(io.github.tuxkoh.bcsfe.core.IoStreams.readAll(input), displayName(uri), null, null, R.string.invalid_save_file);
        } catch (Exception error) {
            reportError("document-read", error);
            Toast.makeText(this, R.string.read_failed, Toast.LENGTH_LONG).show();
        }
    }

    private boolean handleSharedIntent(Intent intent){
        if(intent==null||!Intent.ACTION_SEND.equals(intent.getAction()))return false;Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);if(uri==null&&intent.getClipData()!=null&&intent.getClipData().getItemCount()>0)uri=intent.getClipData().getItemAt(0).getUri();if(uri==null){Toast.makeText(this,R.string.shared_import_failed,Toast.LENGTH_LONG).show();return true;}loadSharedDocument(uri);intent.setAction(null);return true;
    }
    private boolean handleViewIntent(Intent intent){
        if(intent==null||!Intent.ACTION_VIEW.equals(intent.getAction()))return false;
        Uri uri=intent.getData();
        if(uri==null){intent.setAction(null);Toast.makeText(this,R.string.invalid_save_file,Toast.LENGTH_LONG).show();return false;}
        // A consumed VIEW intent must not suppress session restoration when
        // the activity is recreated (for example after a locale change).
        loadExternalDocument(uri);intent.setAction(null);intent.setData(null);return true;
    }
    private void loadExternalDocument(Uri uri){
        try(InputStream input=getContentResolver().openInputStream(uri)){
            if(input==null)throw new IOException("No stream");
            byte[] data=io.github.tuxkoh.bcsfe.core.IoStreams.readAll(input);
            SaveDocument parsed=SaveDocument.open(data);
            openImportedDocument(parsed,data,displayName(uri),null);
        }catch(Exception error){
            Toast.makeText(this,R.string.invalid_save_file,Toast.LENGTH_LONG).show();
            if(document==null)showHome();
        }
    }
    private void exportDebugBundle(){
        if(sessionId==null){Toast.makeText(this,R.string.debug_export_unavailable,Toast.LENGTH_SHORT).show();return;}
        // Explain exactly what will be shared before touching the export cache.  Keep
        // this text shared with README.txt so the consent dialog and the bundle do
        // not drift apart.
        new AppDialog(this)
                .setTitle(R.string.debug_export_title)
                .setMessage(R.string.debug_bundle_readme)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.debug_export_confirm,
                        (dialog, which) -> createAndShareDebugBundle())
                .show();
    }

    private void createAndShareDebugBundle(){
        try{
            File dir=new File(getCacheDir(),"exports");
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create export cache");
            File zip=new File(dir,"BCSFE-diagnostic-"+System.currentTimeMillis()+".zip");
            File session=sessionStore.debugFolder(sessionId);
            try(ZipOutputStream output=new ZipOutputStream(new FileOutputStream(zip))){
                addZipText(output,"README.txt",getString(R.string.debug_bundle_readme));
                addZipDirectory(output,session,"save-session");
            }
            Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",zip);
            Intent share=new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM,uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share,getString(R.string.debug_export_title)));
        }catch(Exception error){reportError("debug-export",error);Toast.makeText(this,R.string.debug_export_failed,Toast.LENGTH_LONG).show();}
    }
    private void addZipDirectory(ZipOutputStream output,File directory,String prefix)throws IOException{
        File[] children=directory.listFiles();if(children==null)return;
        for(File child:children){String name=prefix+"/"+child.getName();if(child.isDirectory())addZipDirectory(output,child,name);else if(!child.getName().endsWith(".password")&&!child.getName().equals("password.txt"))addZipFile(output,child,name);}
    }
    private void addZipFile(ZipOutputStream output,File file,String name)throws IOException{
        output.putNextEntry(new ZipEntry(name));try(InputStream input=new FileInputStream(file)){byte[] buffer=new byte[8192];int count;while((count=input.read(buffer))!=-1)output.write(buffer,0,count);}output.closeEntry();
    }
    private void addZipText(ZipOutputStream output,String name,String value)throws IOException{output.putNextEntry(new ZipEntry(name));output.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));output.closeEntry();}
    private void loadSharedDocument(Uri uri){
        try(InputStream input=getContentResolver().openInputStream(uri)){if(input==null)throw new IllegalStateException();openImportedBytes(io.github.tuxkoh.bcsfe.core.IoStreams.readAll(input),displayName(uri),null,null,R.string.shared_import_failed);}
        catch(Exception error){reportError("shared-import", error);Toast.makeText(this,R.string.shared_import_failed,Toast.LENGTH_LONG).show();}
    }

    private void openImportedBytes(byte[] data, String name, String password, SaveDocument.Region hint, int invalidMessage) throws Exception {
        openImportedBytes(data, name, password, hint, invalidMessage, null);
    }

    private void openImportedBytes(byte[] data, String name, String password, SaveDocument.Region hint, int invalidMessage, java.util.function.Consumer<SaveDocument> mutator) throws Exception {
        try {
            openImportedDocument(SaveDocument.open(data), data, name, password, mutator);
        } catch (IllegalArgumentException invalid) {
            captureError("save-parse", invalid, data);
            new AppDialog(this).setTitle(R.string.force_load_title).setMessage(R.string.force_load_message)
                    .setNegativeButton(R.string.close, null).setPositiveButton(R.string.force_load_confirm, (dialog, which) -> {
                        try {
                            openImportedDocument(SaveDocument.openForInspection(data, hint), data, name, password, mutator);
                        } catch (Exception error) {
                            reportError("save-force-import", error, data);
                            Toast.makeText(this, invalidMessage, Toast.LENGTH_LONG).show();
                        }
                    }).show();
        }
    }

    private void openImportedDocument(SaveDocument replacement, byte[] original, String name, String password) throws Exception {
        openImportedDocument(replacement, original, name, password, null);
    }

    private void openImportedDocument(SaveDocument replacement, byte[] original, String name, String password, java.util.function.Consumer<SaveDocument> mutator) throws Exception {
        if (mutator != null) mutator.accept(replacement);
        byte[] data = replacement.toBytes();
        SessionStore.Session session = sessionStore.create(data, name, password);
        sessionId = session.id;
        document = replacement;
        workingCopy = data;
        synchronized (apiDocumentLock) { apiInitialCopy = data.clone(); }
        openedName = name;
        accountPassword = password;
        showEditor();
        refreshSessionList();
    }

    private void chooseLocalSave() {
        if(rootReadInProgress)return;
        if (!rootAvailable) { Toast.makeText(this, R.string.root_not_detected, Toast.LENGTH_SHORT).show(); return; }
        Toast.makeText(this, R.string.root_checking, Toast.LENGTH_SHORT).show();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                RootAccess.Detection detection = RootAccess.detect();
                List<SaveDocument.Region> saves = detection.saveRegions();
                List<SaveDocument.Region> installed = detection.installedRegions();
                runOnUiThread(() -> {
                    if (!saves.isEmpty()) {
                        chooseLocalRegion(saves);
                    } else if (!installed.isEmpty()) {
                        chooseCreateForInstalledRegion(installed);
                    } else {
                        chooseCustomPackageOnly();
                    }
                });
            } catch (Exception error) {
                reportError("root-detect", error);
                runOnUiThread(() -> Toast.makeText(this, R.string.root_not_detected, Toast.LENGTH_LONG).show());
            }
        });
    }

    private void chooseLocalRegion(List<SaveDocument.Region> regions) {
        String[] labels = new String[regions.size()+1];
        for (int i = 0; i < regions.size(); i++) labels[i] = regionDisplay(regions.get(i));
        labels[regions.size()] = getString(R.string.root_custom_package);
        new AppDialog(this).setTitle(R.string.root_choose_game).setItems(labels, (dialog, which) -> {
            if (which < regions.size()) loadLocalSave(regions.get(which)); else requestCustomPackage(false);
        })
                .setNegativeButton(R.string.close, null).show();
    }

    private void chooseCreateForInstalledRegion(List<SaveDocument.Region> regions) {
        String[] labels = new String[regions.size()+1];
        for (int i = 0; i < regions.size(); i++) labels[i] = regionDisplay(regions.get(i));
        labels[regions.size()]=getString(R.string.root_custom_package);
        new AppDialog(this).setTitle(R.string.root_no_save).setItems(labels, (dialog, which) -> {
            if(which<regions.size())createNewSave(regions.get(which), labels[which]); else requestCustomPackage(false);
        })
                .setNegativeButton(R.string.close, null).show();
    }

    private void chooseCustomPackageOnly() {
        new AppDialog(this).setTitle(R.string.root_choose_game)
                .setItems(new String[]{getString(R.string.root_custom_package)}, (dialog, which) -> requestCustomPackage(false))
                .setNegativeButton(R.string.close,null).show();
    }

    private void loadLocalSave(SaveDocument.Region region) {
        loadLocalSave("jp.co.ponos." + region.packageSuffix(), regionDisplay(region), region);
    }

    private void loadLocalSave(String packageName, String displayName) {
        loadLocalSave(packageName, displayName, null);
    }

    private void loadLocalSave(String packageName, String displayName, SaveDocument.Region region) {
        if(rootReadInProgress)return;
        android.widget.CheckBox replacementChoice=replacementAccountChoice(false);
        new AppDialog(this).setTitle(R.string.root_load_save)
                .setMessage(getString(R.string.root_read_confirm,displayName)).setView(replacementChoice)
                .setNegativeButton(R.string.close,null).setPositiveButton(R.string.root_read_action,
                        (d,w)->readLocalSave(packageName,displayName,region,replacementChoice.isChecked())).show();
    }

    private void readLocalSave(String packageName,String displayName,SaveDocument.Region region,boolean createReplacement) {
        if(rootReadInProgress)return;
        rootReadInProgress=true;
        Toast.makeText(this,createReplacement?R.string.root_reading_replacement:R.string.root_reading,Toast.LENGTH_LONG).show();
        networkExecutor.execute(() -> {
            try {
                byte[] data = RootAccess.readSave(packageName);
                TransferClient.ReplacementSave imported=RootSaveLoader.prepareCopy(data,region,null,createReplacement);
                runOnUiThread(() -> {
                    rootReadInProgress=false;
                    if(!activityActive())return;
                    try { openImportedDocument(imported.document,data,"SAVE_DATA ("+displayName+")",imported.password); Toast.makeText(this,createReplacement?R.string.root_read_replacement_success:R.string.root_load_success,Toast.LENGTH_SHORT).show(); }
                    catch (Exception error) { reportError("root-save-open", error, null); Toast.makeText(this,R.string.root_load_failed,Toast.LENGTH_LONG).show(); }
                });
            } catch (UnsupportedOperationException | IllegalArgumentException error) {
                runOnUiThread(() -> {
                    rootReadInProgress=false;
                    if(activityActive())new AppDialog(this).setTitle(R.string.root_load_save)
                            .setMessage(R.string.root_replacement_unsupported).setPositiveButton(R.string.close,null).show();
                });
            } catch (Exception error) {
                logNetworkFailure("root-replacement-account",error,null);
                runOnUiThread(() -> {
                    rootReadInProgress=false;
                    if(activityActive())Toast.makeText(this,createReplacement?R.string.root_read_replacement_failed:R.string.root_load_failed,Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void requestCustomPackage(boolean writing) {
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint(R.string.root_custom_package_hint);
        new AppDialog(this).setTitle(R.string.root_custom_package).setView(dialogInput(field))
                .setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{
                    String packageName=field.getText().toString().trim();
                    if(!packageName.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")){Toast.makeText(this,R.string.root_invalid_package,Toast.LENGTH_SHORT).show();return;}
                    if(writing){rootWritePackage=packageName;confirmRootWrite();}else loadLocalSave(packageName,packageName);
                }).show();
    }

    private void chooseRootWriteTarget() {
        String[] options={regionDisplay(document.region()),getString(R.string.root_custom_package)};
        new AppDialog(this).setTitle(R.string.root_write_target).setItems(options,(d,which)->{
            if(which==0){rootWritePackage=null;confirmRootWrite();}else requestCustomPackage(true);
        }).setNegativeButton(R.string.close,null).show();
    }

    private String regionDisplay(SaveDocument.Region region) {
        String[] labels = getResources().getStringArray(R.array.transfer_regions);
        return labels[region.ordinal()];
    }

    private void showEditor() throws Exception {
        initializeRankIncreaseTracking();
        screen = Screen.EDITOR;
        title.setText(openedName);
        View view = inflate(R.layout.screen_editor);

        TextView fileInfo = view.findViewById(R.id.fileInfo);
        // Use the whole green header as the secret trigger, rather than the tiny
        // label itself. This makes the three-tap gesture usable on touch screens
        // and keeps it working when the title is translated or resized.
        View editorHeader=view.findViewById(R.id.editorHeaderCard);
        editorHeader.setOnClickListener(new View.OnClickListener(){
            long lastTap=0; int taps=0;
            @Override public void onClick(View v){
                long now=android.os.SystemClock.uptimeMillis();
                taps=(now-lastTap<650)?taps+1:1; lastTap=now;
                if(taps>=3){taps=0;exportDebugBundle();}
            }
        });
        String hash = hex(MessageDigest.getInstance("SHA-256").digest(workingCopy)).substring(0, 16);
        fileInfo.setText(getString(R.string.file_summary, openedName,
                getString(R.string.bytes_format, workingCopy.length), hash));

        showEditorCategories(view);
        showUnsupportedImportWarningIfNeeded();
        if (document.hasIncompleteModernTail() && !String.valueOf(sessionId).equals(incompleteTailWarningKey)) {
            incompleteTailWarningKey = String.valueOf(sessionId);
            requestModernTailRepair(null);
        }
    }

    private void initializeRankIncreaseTracking() {
        if (rankTrackedDocument == document) return;
        rankTrackedDocument = document;
        rankIncreaseTracker = null;
        try {
            if (document != null && document.hasCatProfile())
                rankIncreaseTracker = new UserRankIncreaseTracker(document.userRank());
        } catch (RuntimeException unavailable) { /* Optional notice must not block import. */ }
    }

    private void checkRankIncreaseAfterEdit() {
        if (rankTrackedDocument != document) { initializeRankIncreaseTracking(); return; }
        if (rankIncreaseTracker == null || rankIncreasePromptPending) return;
        try {
            if (!rankIncreaseTracker.record(document.userRank())) return;
        } catch (RuntimeException unavailable) { return; }
        SaveDocument expected = document;
        rankIncreasePromptPending = true;
        // Editors may reopen their own dialog after saving. Show the notice
        // afterwards so it stays above the batch editor rather than behind it.
        content.post(() -> {
            if (!activityActive() || document != expected || screen != Screen.EDITOR) {
                rankIncreasePromptPending = false;
                return;
            }
            AlertDialog prompt = new AppDialog(this).setTitle(R.string.rank_increase_title)
                    .setMessage(R.string.rank_increase_message)
                    .setNegativeButton(R.string.close, null)
                    .setPositiveButton(R.string.clear_rank_notifications, (dialog, which) -> {
                        if (document == expected) runFieldAction(this::clearRankNotifications);
                    }).create();
            prompt.setOnDismissListener(dialog -> rankIncreasePromptPending = false);
            prompt.show();
        });
    }

    private void clearRankNotifications() {
        document.closeUserRankNotifications();
        rankIncreaseTracker = new UserRankIncreaseTracker(document.userRank());
        rankTrackedDocument = document;
        if (persistSession(true, "clear_rank_notifications"))
            Toast.makeText(this, R.string.edit_applied, Toast.LENGTH_SHORT).show();
    }

    private boolean requestModernTailRepair(Runnable next) {
        if (document == null || !document.hasIncompleteModernTail()) return false;
        SaveDocument expected = document;
        new AppDialog(this).setTitle(R.string.incomplete_tail_title)
                .setMessage(R.string.incomplete_tail_message)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.incomplete_tail_repair, (dialog, which) -> {
                    if (document != expected) return;
                    try {
                        document.repairIncompleteModernTail();
                        workingCopy = document.toBytes();
                        if (!persistSession(true, "repair_native_tail")) return;
                        showEditor();
                        if (next != null) next.run();
                    } catch (Exception error) { showFieldError(error); }
                }).show();
        return true;
    }

    private void showUnsupportedImportWarningIfNeeded() {
        if (document == null || !document.needsUnsupportedImportWarning()) return;
        String key=String.valueOf(sessionId)+":"+document.region().code()+":"+document.gameVersion();
        if (key.equals(unsupportedWarningKey)) return;
        unsupportedWarningKey=key;
        new AppDialog(this)
                .setTitle(R.string.unsupported_import_warning_title)
                .setMessage(R.string.unsupported_import_warning)
                .setPositiveButton(R.string.close,null)
                .show();
    }

    private EditorSearch editorSearch() {
        EditorSearch index = new EditorSearch(getResources());
        String[] features = visibleArray(R.array.feature_names);
        for (int i=0; i<FEATURE_RANGES.length; i++)
            index.registerLabels(String.valueOf(i+1),Arrays.copyOfRange(features,FEATURE_RANGES[i][0],FEATURE_RANGES[i][1]));
        index.registerLabels("2-5-2",new String[]{getString(R.string.endless_one_action),getString(R.string.endless_all_action)});
        index.register("4-5",R.array.event_map_types,null);
        index.register("7-1",R.array.seed_labels,null);
        index.register("1-2",R.array.transfer_regions,null);
        int[] versions = io.github.tuxkoh.bcsfe.core.GameVersions.conversionTargets(document.region());
        String[] byId = new String[versions.length];
        for (int i=0; i<versions.length; i++) byId[versions.length-1-i]=formatVersion(versions[i]);
        index.registerLabels("1-3",byId);
        index.register("1-1",R.array.save_management_actions,null);
        index.register("2-3",R.array.ticket_labels,null);
        index.register("2-4",R.array.advanced_item_labels,null);
        index.register("2-5",R.array.battle_item_actions,null);
        index.register("2-5-1",R.array.battle_item_names,this::editBattleItems);
        index.register("2-5-2",0,this::editEndlessBattleItems);
        index.register("2-6",R.array.consumable_groups,null);
        index.register("2-6-1",R.array.catseye_names,() -> editArray(R.string.catseyes_title,
                R.string.catseye_label,document::catseyes,document::setCatseye));
        index.register("2-6-2",R.array.catfruit_actions,this::editCatfruit);
        index.register("2-6-2-1",R.array.catfruit_names,() -> editArray(R.string.catfruit_title,
                R.string.catfruit_label,document::catfruit,document::setCatfruit));
        index.register("2-6-3",R.array.catamin_names,() -> editArray(R.string.catamins_title,
                R.string.catamin_label,document::catamins,document::setCatamin));
        index.register("2-7",R.array.orb_material_actions,null);
        index.register("2-7-1",R.array.talent_orb_actions,this::editTalentOrbs);
        index.register("2-7-1-4",R.array.talent_orb_grades,this::chooseBatchOrbGrade);
        index.register("2-7-2",R.array.base_material_names,this::editBaseMaterials);
        index.register("2-8",R.array.event_item_actions,null);
        index.register("2-8-3",R.array.treasure_groups,this::editTreasureGroup);
        index.register("2-8-4",R.array.scheme_item_actions,this::editSchemeItems);
        index.register("3-1",R.array.cat_editor_actions,null);
        index.register("3-1-1",0,this::editCatById);
        index.register("3-2",R.array.form_actions,null);
        index.register("3-3",R.array.cat_extra_actions,null);
        index.register("3-4",R.array.storage_skill_actions,null);
        index.register("3-4-5",R.array.special_skill_names,this::editSpecialSkills);
        index.register("4-1",R.array.story_actions,null);
        index.register("4-2",R.array.treasure_aku_actions,null);
        index.register("4-2-4",0,this::editOutbreaks);
        index.register("4-3",R.array.challenge_actions,null);
        index.register("4-4",R.array.enigma_gauntlet_actions,null);
        index.register("4-6",R.array.uncanny_map_names,null);
        index.register("4-7",R.array.legend_map_names,null);
        index.register("5-1",R.array.gamatoto_actions,null);
        index.register("5-2",R.array.ototo_actions,null);
        index.register("5-2-1",R.array.base_material_names,this::editBaseMaterials);
        index.register("5-2-3",0,this::editCannon);
        index.register("5-3",R.array.shrine_actions,null);
        index.register("6-1",R.array.account_info_actions,null);
        index.register("6-2",R.array.account_operation_actions,null);
        index.register("8-1",R.array.crash_fix_actions,null);
        index.register("8-2",R.array.menu_fix_actions,null);
        index.register("9-1",R.array.lineup_gambling_actions,null);
        index.register("9-2",R.array.other_guide_actions,null);
        index.register("9-3",R.array.reward_mission_actions,null);
        index.register("9-3-1",R.array.reward_actions,this::editRewards);
        index.register("9-3-2",0,this::editLabyrinthMedals);
        index.register("9-3-3",R.array.mission_actions,this::editMissions);
        index.register("9-3-4",R.array.game_medal_actions,this::showGameMedals);
        index.register("9-4",R.array.pass_restart_actions,null);
        return index;
    }

    private void openBatch() {
        SaveDocument source = document;
        activeFeatureId = -1;
        pages.select(getString(R.string.batch_section), () ->
                new BatchEditor(this,pages,source,networkExecutor,editorSearch(),this::normalizeSearch,result -> {
                    if (document != source) {
                        Toast.makeText(this,R.string.batch_unsupported,Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (result.region()!=source.region()) {
                        String destination = getResources().getStringArray(R.array.transfer_regions)[result.region().ordinal()];
                        String warning = getString(R.string.batch_region_warning,destination,
                                formatVersion(result.gameVersion()),getString(R.string.convert_region_warning));
                        new AppDialog(this).setTitle(R.string.convert_region_title).setMessage(warning)
                                .setNegativeButton(android.R.string.cancel,null)
                                .setPositiveButton(android.R.string.ok,(d,w) -> {
                                    if (document==source) convertRegion(result.region(),result);
                                }).show();
                        return;
                    }
                    byte[] previous = workingCopy;
                    document = result;
                    rankTrackedDocument = result;
                    if (!persistSession(true,"batch")) {
                        document = source;
                        rankTrackedDocument = source;
                        workingCopy = previous;
                        return;
                    }
                    try { showEditor(); } catch (Exception error) { showFieldError(); }
                    Toast.makeText(this,R.string.edit_applied,Toast.LENGTH_SHORT).show();
                }));
    }

    private void showEditorCategories(View view) throws Exception {
        activeFeatureId=-1;
        String[] categories = visibleArray(R.array.category_names);
        EditorSearch submenus = editorSearch();
        String[] features = visibleArray(R.array.feature_names);
        String[] featureEnglish = localeArray(R.array.feature_names, Locale.ENGLISH);
        String[] featureSimplified = localeArray(R.array.feature_names, Locale.SIMPLIFIED_CHINESE);
        String[] featureTraditional = localeArray(R.array.feature_names, Locale.TRADITIONAL_CHINESE);
        ListView list = view.findViewById(R.id.featureList);
        EditText search = view.findViewById(R.id.search);
        search.setVisibility(View.VISIBLE);
        search.setHint(R.string.search_features);
        TextView info=view.findViewById(R.id.fileInfo); if(!info.getText().toString().contains(getString(R.string.choose_category))) info.append("\n"+getString(R.string.choose_category));
        Runnable filter = () -> {
            String query = java.text.Normalizer.normalize(search.getText().toString(),
                    java.text.Normalizer.Form.NFKC).trim();
            if (query.isEmpty()) {
                List<String> shown = new ArrayList<>(Arrays.asList(categories));
                list.setAdapter(new EditorRowAdapter(shown, ""));
                list.setOnItemClickListener((parent,row,position,id)->showFeatureCategory(categories[position], position));
                return;
            }
            if (query.matches("3-1-1-(0|[1-9][0-9]{0,4})(-[1-6])?")) {
                int cat = Integer.parseInt(query.split("-")[3]);
                if (document.hasCatProfile() && cat < document.catCount()) {
                    String path = "3-1-1-" + cat;
                    String name = CatPicker.title(this,document,cat);
                    submenus.registerCat(path,name,() -> editIndividualCat(cat,name),() -> editTalents(cat));
                }
            }
            if (query.matches("[1-9][0-9]*(-[0-9]+){2,6}")) {
                String label = submenus.label(query);
                for (int i=0; label!=null && i<features.length; i++) {
                    if (!query.startsWith(featurePath(i)+"-")) continue;
                    int feature = i;
                    EditorRowAdapter result = new EditorRowAdapter(java.util.Collections.singletonList(label),features[i]);
                    result.path = query;
                    list.setAdapter(result);
                    list.setOnItemClickListener((parent,row,position,id) ->
                            submenus.open(pages,query,() -> dispatchFeature(feature)));
                    return;
                }
            }
            List<String> shown = new ArrayList<>();
            List<String> owners = new ArrayList<>();
            List<Integer> indexes = new ArrayList<>();
            for (int index=0; index<features.length; index++) {
                if (!featurePath(index).equals(query) && !matchesFuzzy(query, features[index],
                        featureEnglish[index], featureSimplified[index], featureTraditional[index])) continue;
                int owner = categoryForFeature(index);
                shown.add(features[index]); owners.add(owner < categories.length ? categories[owner] : ""); indexes.add(index);
            }
            list.setAdapter(new EditorRowAdapter(shown, owners, indexes));
            list.setOnItemClickListener((parent,row,position,id)->dispatchFeature(indexes.get(position)));
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { filter.run(); }
            public void afterTextChanged(Editable s) {}
        });
        filter.run();
        configureEditorActions(view);
    }

    private int categoryForFeature(int featureIndex) {
        for (int category=0; category<FEATURE_RANGES.length; category++) if (featureIndex >= FEATURE_RANGES[category][0] && featureIndex < FEATURE_RANGES[category][1]) return category;
        return -1;
    }

    private final class EditorRowAdapter extends ArrayAdapter<String> {
        private final List<String> values;
        private final List<String> metas;
        EditorRowAdapter(List<String> values, String meta) {
            this(values, java.util.Collections.nCopies(values.size(), meta), null);
        }
        private final List<Integer> indexes;
        String path;
        EditorRowAdapter(List<String> values, List<String> metas, List<Integer> indexes) {
            super(MainActivity.this, 0, values);
            this.values = values;
            this.metas = metas;
            this.indexes = indexes;
        }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled == null ? LayoutInflater.from(MainActivity.this).inflate(R.layout.row_editor_item, parent, false) : recycled;
            if (row.getTag() == null) {
                row.setTag(Boolean.TRUE); row.setAlpha(0f); row.setTranslationY(dp(10));
                row.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(position * 24L, 180L)).setDuration(220).start();
            }
            TextView number = row.findViewById(R.id.rowIndex);
            number.setText(path != null ? path : indexes == null ? String.valueOf(position + 1) : featurePath(indexes.get(position)));
            ((TextView) row.findViewById(R.id.rowTitle)).setText(values.get(position));
            String meta = position < metas.size() ? metas.get(position) : "";
            TextView rowMeta = row.findViewById(R.id.rowMeta);
            rowMeta.setText(meta);
            rowMeta.setVisibility(meta == null || meta.isEmpty() ? View.GONE : View.VISIBLE);
            return row;
        }
    }

    private void showFeatureCategory(String title, int category) {
        int from = FEATURE_RANGES[category][0], to = FEATURE_RANGES[category][1];
        String[] features = Arrays.copyOfRange(visibleArray(R.array.feature_names), from, to);
        if (EditorPages.classic(this)) {
            EditText search=content.findViewById(R.id.search);
            ListView list=content.findViewById(R.id.featureList);
            android.widget.ListAdapter previous=list.getAdapter();
            android.widget.AdapterView.OnItemClickListener listener=list.getOnItemClickListener();
            int first=list.getFirstVisiblePosition();
            int top=list.getChildCount()==0 ? 0 : list.getChildAt(0).getTop();
            search.setVisibility(View.GONE);
            list.setAdapter(new EditorRowAdapter(Arrays.asList(features),""));
            list.setOnItemClickListener((parent,row,i,id) -> dispatchFeature(from+i));
            classicCategoryBack=() -> {
                search.setVisibility(View.VISIBLE);
                list.setAdapter(previous);
                list.setOnItemClickListener(listener);
                list.setSelectionFromTop(first,top);
                classicCategoryBack=null;
            };
            return;
        }
        pages.select(String.valueOf(category + 1), () ->
                pages.menu(title, features, i -> dispatchFeature(from + i)));
    }

    private String featurePath(int index) {
        int category = categoryForFeature(index);
        return (category + 1) + "-" + (index - FEATURE_RANGES[category][0] + 1);
    }

    /** Reads the rendered resource text itself; never uses the XML resource name/key. */
    private String[] visibleArray(int arrayId) {
        CharSequence[] visible = getResources().getTextArray(arrayId);
        String[] result = new String[visible.length];
        for (int i = 0; i < visible.length; i++) result[i] = visible[i].toString();
        return result;
    }

    /** Returns the text users actually see in a selected locale, not a resource key. */
    private String[] localeArray(int arrayId, Locale locale) {
        try {
            android.content.res.Configuration configuration = new android.content.res.Configuration(getResources().getConfiguration());
            configuration.setLocale(locale);
            configuration.setLocales(new android.os.LocaleList(locale));
            CharSequence[] visible = createConfigurationContext(configuration).getResources().getTextArray(arrayId);
            String[] result = new String[visible.length];
            for (int i = 0; i < visible.length; i++) result[i] = visible[i].toString();
            return result;
        } catch (RuntimeException ignored) { return getResources().getStringArray(arrayId); }
    }

    private boolean matchesFuzzy(String query, String localized, String english, String simplified, String traditional) {
        if (query == null || query.trim().isEmpty()) return true;
        String needle = normalizeSearch(query);
        return fuzzyContains(normalizeSearch(localized), needle)
                || fuzzyContains(normalizeSearch(english), needle)
                || fuzzyContains(normalizeSearch(simplified), needle)
                || fuzzyContains(normalizeSearch(traditional), needle);
    }

    private boolean fuzzyContains(String text, String needle) {
        if (needle.isEmpty()) return true;
        if (text.contains(needle)) return true;
        int next=0;
        for (int i=0;i<text.length() && next<needle.length();i++) if(text.charAt(i)==needle.charAt(next))next++;
        return next==needle.length();
    }

    private android.icu.text.Transliterator searchTransliterator;

    private String normalizeSearch(String value) {
        if (value == null) return "";
        String normalized=value.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        try {
            if (searchTransliterator == null)
                searchTransliterator = android.icu.text.Transliterator.getInstance("Traditional-Simplified");
            return searchTransliterator.transliterate(normalized);
        }
        catch (RuntimeException ignored) { return normalized; }
    }
    private void dispatchFeature(int id) {
        pages.select(featurePath(id), () -> openFeature(id));
    }
    private void openFeature(int id) {
        activeFeatureId=id;
        try { switch(id) {
            case 0 -> editSaveManagement(); case 1 -> editRegion(); case 2 -> editVersion(); case 3 -> confirmUpload();
            case 4 -> editNumber(R.string.catfood_label,document.catFood(),document::setCatFood); case 5 -> editNumber(R.string.xp_label,document.xp(),document::setXp);
            case 6 -> editTickets(); case 7 -> editAdvancedItems(); case 8 -> editBattleItemsMenu(); case 9 -> chooseConsumableGroup(); case 10 -> editOrbsAndMaterials(); case 11 -> editEventItems();
            case 12 -> editCats(); case 13 -> editCatForms(); case 14 -> editCatExtras(); case 15 -> editStorageAndSkills();
            case 16 -> editStory(); case 17 -> editTreasuresAndAku(); case 18 -> editChallengeAndDojo(); case 19 -> editEnigmaAndGauntlets();
            case 20 -> editEventMaps();
            case 21 -> editMapChoice(new SaveDocument.StageMap[]{SaveDocument.StageMap.UNCANNY,SaveDocument.StageMap.CATAMIN,SaveDocument.StageMap.BEHEMOTH},R.array.uncanny_map_names);
            case 22 -> editMapChoice(new SaveDocument.StageMap[]{SaveDocument.StageMap.LEGEND_QUEST,SaveDocument.StageMap.TOWER,SaveDocument.StageMap.ZERO_LEGENDS},R.array.legend_map_names);
            case 23 -> editGamatoto(); case 24 -> editOtoto(); case 25 -> editCatShrine(); case 26 -> editAccountInfo(); case 27 -> showAccountOperations(); case 28 -> editSeeds();
            case 29 -> editCrashFixes(); case 30 -> editMenuFixes(); case 31 -> editLineupsAndGambling(); case 32 -> editOtherGuide(); case 33 -> editRewardsMissionsMedals(); case 34 -> editPassAndRestart();
            default -> Toast.makeText(this,R.string.invalid_feature,Toast.LENGTH_SHORT).show();
        }} catch (RuntimeException error) { showFieldError(error); }
    }
    private void editRewardsMissionsMedals() { String[] choices=getResources().getStringArray(R.array.reward_mission_actions);pages.menu(R.string.rewards_missions_title, choices, i -> {if(i==0)editRewards();else if(i==1)editLabyrinthMedals();else if(i==2)editMissions();else showGameMedals();}); }
    private void editLabyrinthMedals() { editArray(R.string.labyrinth_medals_title,R.string.labyrinth_medal_label,document::labyrinthMedals,document::setLabyrinthMedal); }
    private void showGameMedals() {
        pages.menu(R.string.game_medals_title, getResources().getTextArray(R.array.game_medal_actions), choice -> runFieldAction(()->GameMedalEditor.show(this,pages,document,choice==0,this::persistApplied,this::showFieldError)));
    }

    private void configureEditorActions(View view) {
        view.findViewById(R.id.batchOpen).setOnClickListener(v -> openBatch());
        view.findViewById(R.id.exportButton).setOnClickListener(v ->
                launchCreateDocument("EDITED_" + (openedName == null ? "SAVE_DATA" : openedName)));
        view.findViewById(R.id.useSaveButton).setOnClickListener(v -> showUseSaveMenu());
        checkRootAccess();
        view.findViewById(R.id.exitButton).setOnClickListener(v -> confirmExit());
        view.findViewById(R.id.historyButton).setOnClickListener(v -> showHistory());
    }

    private void showUseSaveMenu() {
        new AppDialog(this).setTitle(R.string.use_save)
                .setItems(R.array.use_save_actions, (dialog, which) -> {
                    if (which == 0) confirmUpload();
                    else if (rootAvailable) chooseRootWriteTarget();
                    else Toast.makeText(this, R.string.root_not_detected, Toast.LENGTH_SHORT).show();
                }).setNegativeButton(R.string.close, null).show();
    }

    private void receiveTransfer() {
        final String[] regionCodes = {"en", "jp", "tw", "kr"};
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(24), dp(4), dp(24), dp(8));
        EditText transfer = new EditText(this); transfer.setHint(R.string.enter_transfer); transfer.setSingleLine(true);
        transfer.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"));
        EditText pin = new EditText(this); pin.setHint(R.string.enter_pin); pin.setSingleLine(true);
        pin.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789"));
        TextView regionLabel = new TextView(this); regionLabel.setText(R.string.transfer_region); regionLabel.setPadding(0,dp(8),0,0);
        Spinner region = new Spinner(this); String[] regionOptions=getResources().getStringArray(R.array.transfer_regions);
        for (int i=0; i<regionOptions.length; i++) regionOptions[i]=AppDialog.option(this,i+1,regionOptions[i]).toString();
        region.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, regionOptions));
        String language=getResources().getConfiguration().getLocales().get(0).getLanguage();
        region.setSelection(language.equals("zh")?2:language.equals("ja")?1:language.equals("ko")?3:0);
        form.addView(transfer); form.addView(pin); form.addView(regionLabel); form.addView(region);
        MaterialButton help = new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);
        help.setText(R.string.transfer_help_get);
        help.setOnClickListener(v->TransferHelp.show(this,false));
        form.addView(help);
        new AppDialog(this).setTitle(R.string.receive_transfer).setView(form).setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.receive_transfer, (dialog, which) -> {
                    Toast.makeText(this, R.string.receiving, Toast.LENGTH_SHORT).show();
                    networkExecutor.execute(() -> {
                        try {
                            int selectedRegion = region.getSelectedItemPosition();
                            TransferClient.ReceivedSave received = TransferClient.receive(transfer.getText().toString().trim(), pin.getText().toString().trim(), regionCodes[selectedRegion]);
                            SaveDocument.Region hint = SaveDocument.Region.values()[selectedRegion];
                            runOnUiThread(() -> { if(!activityActive())return; try {
                                openImportedBytes(received.data, "SAVE_DATA", received.password, hint, R.string.receive_failed,
                                        replacement -> {
                                            // Unsupported/forced-import saves are intentionally read-only.
                                            // Their layout may have shifted, so applying the server token
                                            // would turn a successful inspection import into an error.
                                            if (replacement.canSetPasswordRefreshToken()
                                                    && received.passwordRefreshToken != null
                                                    && !received.passwordRefreshToken.isEmpty()) {
                                                try {
                                                    replacement.setPasswordRefreshToken(received.passwordRefreshToken);
                                                } catch (RuntimeException unavailable) {
                                                    // The refresh token is optional for opening the save.  A
                                                    // malformed/unsupported token field must not reject the
                                                    // received document or change its original bytes.
                                                }
                                            }
                                        });
                            } catch (Exception error) { logNetworkFailure("receive-open",error,received.data);Toast.makeText(this, R.string.receive_failed, Toast.LENGTH_LONG).show(); } });
                        } catch (Exception error) { logNetworkFailure("receive",error);runOnUiThread(() -> {if(activityActive())Toast.makeText(this, R.string.receive_failed, Toast.LENGTH_LONG).show();}); }
                    });
                }).show();
    }
    private boolean activityActive(){return !isFinishing()&&!isDestroyed();}
    @Override protected void onDestroy(){
        if (pages != null) pages.clear();
        if (localApiServer != null) localApiServer.stop();
        if (seedProgressDialog != null) seedProgressDialog.dismiss();
        activeSeedLicenseKey = null;
        networkExecutor.shutdownNow();
        seedExecutor.shutdownNow();
        super.onDestroy();
    }
    private void confirmUpload() {
        if (document == null || (!document.hasItemProfile() && !document.canAttemptUnsafeUpload())) { unsupportedVersion(); return; }
        if (requestModernTailRepair(this::confirmUpload)) return;
        if (document.canAttemptUnsafeUpload()) {
            new AppDialog(this).setTitle(R.string.force_upload_title)
                    .setMessage(R.string.force_upload_message).setNegativeButton(R.string.close, null)
                    .setPositiveButton(R.string.force_upload_confirm, (dialog, which) -> beginUploadConfirmation()).show();
            return;
        }
        beginUploadConfirmation();
    }
    private void beginUploadConfirmation() {
        android.widget.CheckBox replacementChoice=replacementAccountChoice(true);
        new AppDialog(this).setTitle(R.string.upload_transfer).setMessage(R.string.upload_warning)
                .setView(replacementChoice)
                .setNegativeButton(R.string.close,null).setPositiveButton(R.string.upload_confirm,(d,w)->uploadAndShowTransferCodes(replacementChoice.isChecked())).show();
    }
    private android.widget.CheckBox replacementAccountChoice(boolean upload) {
        android.widget.CheckBox choice=new android.widget.CheckBox(this);
        choice.setText(upload?R.string.replace_account_before_upload:R.string.replace_account_before_load);
        choice.setChecked(true);
        choice.setMinHeight(dp(56));
        choice.setPadding(dp(20),dp(8),dp(20),dp(8));
        return choice;
    }
    private void confirmRootWrite() {
        if (document == null) return;
        if (requestModernTailRepair(this::confirmRootWrite)) return;
        if(rootWriteInProgress)return;
        if(!document.isOfficiallySupportedVersion()||!document.hasItemProfile()){
            new AppDialog(this).setTitle(R.string.root_write_save).setMessage(R.string.root_replacement_unsupported)
                    .setPositiveButton(R.string.close,null).show();return;
        }
        String target=rootWritePackage==null?regionDisplay(document.region()):rootWritePackage;
        android.widget.CheckBox replacementChoice=replacementAccountChoice(false);
        new AppDialog(this).setTitle(R.string.root_write_save)
                .setMessage(getString(R.string.root_write_confirm, target)).setView(replacementChoice)
                .setNegativeButton(R.string.close, null).setPositiveButton(R.string.root_write_action, (d,w)->writeCurrentSaveToGame(replacementChoice.isChecked())).show();
    }

    private boolean uploadAndShowTransferCodes(boolean createReplacement) {
        if(!persistSession(true))return false;
        Toast.makeText(this,R.string.uploading,Toast.LENGTH_SHORT).show();
        byte[] source=document.toBytes();
        SaveDocument.Region sourceRegion=document.region();
        String savedPassword=accountPassword;
        networkExecutor.execute(()->{try{SaveDocument uploadSource=SaveDocument.openForUpload(source, sourceRegion);TransferClient.UploadResult result=TransferClient.upload(uploadSource,savedPassword,createReplacement);SaveDocument replacement=uploadSource.canAttemptUnsafeUpload() ? SaveDocument.openForInspection(result.updatedSave, uploadSource.region()) : SaveDocument.open(result.updatedSave);runOnUiThread(()->{document=replacement;workingCopy=result.updatedSave;accountPassword=result.password;persistSession(true);showTransferCodes(result);});}catch(Exception e){logNetworkFailure("upload",e,source);runOnUiThread(()->{Toast.makeText(this,R.string.upload_failed,Toast.LENGTH_LONG).show();});}});
        return true;
    }

    private boolean writeCurrentSaveToGame(boolean createReplacement) {
        if (!rootAvailable || document == null) { Toast.makeText(this, R.string.root_not_detected, Toast.LENGTH_SHORT).show(); return false; }
        if(rootWriteInProgress)return false;
        if (!persistSession(true)) return false;
        rootWriteInProgress=true;
        String targetPackage = rootWritePackage;
        SaveDocument sourceDocument=document;
        String sourceSession=sessionId;
        String sourceName=openedName;
        String sourcePassword=accountPassword;
        SaveDocument.Region sourceRegion=sourceDocument.region();
        byte[] source = sourceDocument.toBytes();
        Toast.makeText(this, createReplacement?R.string.root_loading_replacement:R.string.root_writing, Toast.LENGTH_LONG).show();
        networkExecutor.execute(() -> {
            try {
                TransferClient.ReplacementSave replacement=RootSaveLoader.load(source,sourceRegion,sourcePassword,createReplacement,(region,data)->{
                    if(targetPackage==null)RootAccess.writeSave(region,data);else RootAccess.writeSave(targetPackage,data);
                });
                // Cache on the worker even if the activity is subsequently destroyed.
                // A changed/deleted source session gets a separate snapshot instead.
                SessionStore.Session cached=null;
                try {
                    cached=sessionStore.savePreparedCopy(sourceSession,source,replacement.document.toBytes(),sourceName,replacement.password);
                } catch(Exception cacheError) {
                    android.util.Log.e("BCSFE-Network","root-replacement-session failed: "+TransferClient.safeError(cacheError));
                }
                SessionStore.Session saved=cached;
                runOnUiThread(() -> {
                    rootWriteInProgress=false;
                    if(!activityActive())return;
                    try {
                        if(saved==null){Toast.makeText(this,R.string.root_replacement_session_failed,Toast.LENGTH_LONG).show();return;}
                        if(document==sourceDocument&&java.util.Objects.equals(sessionId,sourceSession)
                                &&Arrays.equals(document.toBytes(),source)){
                            sessionStore.setCurrent(saved.id);
                            sessionId=saved.id;document=replacement.document;workingCopy=saved.save;accountPassword=replacement.password;
                        }
                        refreshSessionList();
                        Toast.makeText(this,createReplacement?R.string.root_replacement_success:R.string.root_write_success,Toast.LENGTH_LONG).show();
                    } catch(Exception error) {
                        reportError("root-replacement-session",error,null);
                        Toast.makeText(this,R.string.root_replacement_session_failed,Toast.LENGTH_LONG).show();
                    }
                });
            } catch (UnsupportedOperationException | IllegalArgumentException error) {
                runOnUiThread(()->{
                    rootWriteInProgress=false;
                    if(activityActive())new AppDialog(this).setTitle(R.string.root_write_save)
                            .setMessage(R.string.root_replacement_unsupported).setPositiveButton(R.string.close,null).show();
                });
            } catch (RootSaveLoader.AccountCreationFailure error) {
                logNetworkFailure("root-replacement-account",error,null);
                runOnUiThread(()->{
                    rootWriteInProgress=false;
                    if(activityActive())Toast.makeText(this,R.string.root_replacement_failed,Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                reportError("root-save-write", error, null);
                runOnUiThread(() -> {
                    rootWriteInProgress=false;
                    if(activityActive())Toast.makeText(this, R.string.root_write_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
        return true;
    }
    private void showTransferCodes(TransferClient.UploadResult result) {
        String text=getString(R.string.transfer_result,result.transferCode,result.pin);
        AlertDialog codes = new AppDialog(this).setTitle(R.string.upload_success).setMessage(text).setNegativeButton(R.string.close,null)
                .setNeutralButton(R.string.transfer_help_use,null)
                .setPositiveButton(R.string.copy_codes,(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.upload_success),text));}).create();
        codes.show();
        codes.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->TransferHelp.show(this,true));
    }
    private void editSaveManagement() { String[] actions=getResources().getStringArray(R.array.save_management_actions);pages.menu(R.string.save_management_title, actions, i -> {if(i==0)launchCreateDocument("EDITED_"+(openedName==null?"SAVE_DATA":openedName));else if(i==1)confirmUpload();else confirmExit();}); }
    private void editRegion() {
        SaveDocument.Region[] regions = SaveDocument.Region.values();
        String[] labels = getResources().getStringArray(R.array.transfer_regions);
        labels[document.region().ordinal()] += getString(R.string.current_suffix);
        pages.menu(R.string.convert_region_title, labels, index -> {
                    SaveDocument.Region target = regions[index];
                    if (target == document.region()) return;
                    String message = getString(R.string.convert_region_warning);
                    int version = document.regionConversionVersion(target);
                    if (version != document.gameVersion()) {
                        message += "\n\n" + getString(R.string.convert_region_compatible_version, formatVersion(version));
                    }
                    new AppDialog(this).setTitle(R.string.convert_region_title).setMessage(message)
                            .setNegativeButton(R.string.close,null)
                            .setPositiveButton(android.R.string.ok,(window, which) -> convertRegion(target)).show();
                });
    }
    private void convertRegion(SaveDocument.Region target) {
        convertRegion(target,null);
    }

    private void convertRegion(SaveDocument.Region target, SaveDocument preparedBatch) {
        if (regionConversionInProgress || !persistSession(true)) return;
        regionConversionInProgress = true;
        Toast.makeText(this,R.string.converting_region,Toast.LENGTH_SHORT).show();
        SaveDocument sourceDocument = document;
        SaveDocument.Region sourceRegion = sourceDocument.region();
        byte[] source = sourceDocument.toBytes();
        String sourceSession = sessionId, sourceName = openedName;
        networkExecutor.execute(() -> {
            try {
                SaveDocument replacement = preparedBatch;
                if (replacement==null) {
                    replacement = SaveDocument.open(source,sourceRegion);
                    replacement.convertRegion(target);
                }
                final SaveDocument converted = replacement;
                TransferClient.AccountResult account = TransferClient.createNewAccount(replacement);
                SessionStore.Session saved = sessionStore.savePreparedCopy(sourceSession,source,replacement.toBytes(),
                        sourceName,account.password);
                runOnUiThread(() -> {
                    regionConversionInProgress = false;
                    if (!activityActive()) return;
                    try {
                        if (document == sourceDocument && java.util.Objects.equals(sessionId,sourceSession)
                                && Arrays.equals(document.toBytes(),source)) {
                            sessionStore.setCurrent(saved.id);
                            sessionId = saved.id;
                            document = converted;
                            workingCopy = saved.save;
                            accountPassword = saved.password;
                            showEditor();
                        }
                        refreshSessionList();
                        Toast.makeText(this,R.string.convert_region_success,Toast.LENGTH_LONG).show();
                    } catch (Exception error) {
                        logNetworkFailure("region-convert-open",error);
                        Toast.makeText(this,R.string.session_save_failed,Toast.LENGTH_LONG).show();
                    }
                });
            } catch (UnsupportedOperationException error) {
                runOnUiThread(() -> {
                    regionConversionInProgress = false;
                    if (activityActive()) new AppDialog(this).setTitle(R.string.convert_region_title)
                            .setMessage(R.string.region_conversion_unavailable).setPositiveButton(R.string.close,null).show();
                });
            } catch (Exception error) {
                logNetworkFailure("region-convert",error);
                runOnUiThread(() -> {
                    regionConversionInProgress = false;
                    if (activityActive()) Toast.makeText(this,R.string.convert_region_failed,Toast.LENGTH_LONG).show();
                });
            }
        });
    }
    private void editVersion() {
        int[] versions = io.github.tuxkoh.bcsfe.core.GameVersions.conversionTargets(document.region());
        String[] labels = new String[versions.length], paths = new String[versions.length];
        for (int i=0; i<versions.length; i++) {
            labels[i] = formatVersion(versions[i])+(versions[i]==document.gameVersion()?getString(R.string.current_suffix):"");
            paths[i] = "1-3-"+(versions.length-i);
        }
        pages.menu(getString(R.string.game_version_title), labels, paths, i -> {
            if (versions[i]==document.gameVersion()) return;
            new AppDialog(this).setTitle(R.string.game_version_title).setMessage(R.string.game_version_warning)
                    .setNegativeButton(R.string.close,null)
                    .setPositiveButton(android.R.string.ok,(x,w)->convertVersion(versions[i])).show();
        });
    }
    private void convertVersion(int target) { try{SaveDocument replacement=SaveDocument.open(document.toBytes());replacement.convertGameVersion(target);sessionStore.save(replacement.toBytes(),openedName,accountPassword);document=replacement;workingCopy=replacement.toBytes();showEditor();Toast.makeText(this,R.string.game_version_success,Toast.LENGTH_LONG).show();}catch(UnsupportedOperationException error){new AppDialog(this).setTitle(R.string.game_version_title).setMessage(getString(R.string.game_version_message,document.gameVersion())).setPositiveButton(R.string.close,null).show();}catch(Exception error){reportError("version-convert",error);Toast.makeText(this,R.string.game_version_failed,Toast.LENGTH_LONG).show();} }
    static String formatVersion(int value) { return (value/10000)+"."+((value/100)%100)+"."+(value%100); }
    private void editAccountInfo() { String[] actions=getResources().getStringArray(R.array.account_info_actions);pages.menu(R.string.account_info_title, actions, i -> {boolean inquiry=i<2;String value=inquiry?document.inquiryCode():document.passwordRefreshToken();if(i%2==1)editString(actions[i],value,inquiry?document::setInquiryCode:document::setPasswordRefreshToken);else new AppDialog(this).setTitle(actions[i]).setMessage(value).setNegativeButton(R.string.close,null).setPositiveButton(R.string.copy_codes,(x,w)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText(actions[i],value))).show();}); }
    private void showAccountOperations() { String[] actions=getResources().getStringArray(R.array.account_operation_actions);pages.menu(R.string.account_operations_title, actions, i -> {if(i==0)new AppDialog(this).setTitle(R.string.account_operations_title).setMessage(R.string.account_operations_warning).setNegativeButton(R.string.close,null).setPositiveButton(R.string.create_account_confirm,(x,w)->createNewAccount()).show();else new AppDialog(this).setTitle(R.string.upload_managed_items).setMessage(R.string.upload_managed_warning).setNegativeButton(R.string.close,null).setPositiveButton(R.string.upload_confirm,(x,w)->uploadManagedItems()).show();}); }
    private void createNewAccount() { Toast.makeText(this,R.string.creating_account,Toast.LENGTH_SHORT).show();byte[] source=document.toBytes();Executors.newSingleThreadExecutor().execute(()->{try{SaveDocument replacement=SaveDocument.open(source);TransferClient.AccountResult account=TransferClient.createNewAccount(replacement);runOnUiThread(()->{document=replacement;accountPassword=account.password;workingCopy=replacement.toBytes();persistSession(true);Toast.makeText(this,R.string.create_account_success,Toast.LENGTH_LONG).show();});}catch(Exception error){logNetworkFailure("create-account",error);runOnUiThread(()->Toast.makeText(this,R.string.create_account_failed,Toast.LENGTH_LONG).show());}}); }
    private void uploadManagedItems() { if(!persistSession(true))return;Toast.makeText(this,R.string.uploading_managed_items,Toast.LENGTH_SHORT).show();Executors.newSingleThreadExecutor().execute(()->{try{TransferClient.ManagedUploadResult result=TransferClient.uploadManagedItems(document,accountPassword);SaveDocument replacement=SaveDocument.open(result.updatedSave);runOnUiThread(()->{document=replacement;workingCopy=result.updatedSave;accountPassword=result.password;persistSession(true);Toast.makeText(this,R.string.upload_managed_success,Toast.LENGTH_LONG).show();});}catch(Exception error){logNetworkFailure("managed-items",error);runOnUiThread(()->Toast.makeText(this,R.string.upload_managed_failed,Toast.LENGTH_LONG).show());}}); }

    private void logNetworkFailure(String action,Exception error) {
        logNetworkFailure(action,error,null);
    }

    private void logNetworkFailure(String action,Exception error,byte[] save) {
        android.util.Log.e("BCSFE-Network",action+" failed: "+TransferClient.safeError(error));
        reportError("network-"+action,error,save);
    }

    private void launchCreateDocument(String suggestedName) {
        if (requestModernTailRepair(() -> launchCreateDocument(suggestedName))) return;
        try {
            createDocument.launch(suggestedName);
        } catch (ActivityNotFoundException | IllegalStateException error) {
            // A few vendor document providers do not expose ACTION_CREATE_DOCUMENT.
            // Fall back to the Android share sheet instead of losing the export.
            shareWorkingCopy();
        }
    }

    private byte[] currentSaveBytes() { return document == null ? workingCopy : document.toBytes(); }

    private void writeDocument(Uri uri) {
        if (uri == null || workingCopy == null) return;
        byte[] data = currentSaveBytes();
        try (OutputStream output = getContentResolver().openOutputStream(uri, "w")) {
            if (output == null) throw new IllegalStateException("No stream");
            output.write(data);
            output.flush();
            Toast.makeText(this, R.string.exported, Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            reportError("document-export", error, workingCopy);
            // Some OEM providers reject mode "wt"/truncate or return no stream.
            // Sharing a private cache URI works with the system Files app and
            // gives the user a second, provider-independent save path.
            shareWorkingCopy();
        }
    }

    private void shareWorkingCopy() {
        if (requestModernTailRepair(this::shareWorkingCopy)) return;
        if (workingCopy == null) return;
        try {
            File dir = new File(getCacheDir(), "exports");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create export cache");
            String name = "EDITED_" + (openedName == null ? "SAVE_DATA" : openedName);
            File file = new File(dir, name.replaceAll("[^A-Za-z0-9._-]", "_"));
            try (FileOutputStream output = new FileOutputStream(file, false)) { output.write(currentSaveBytes()); }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent share = new Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, getString(R.string.export_save)));
        } catch (Exception error) {
            reportError("document-share-export", error, workingCopy);
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
        }
    }

    private interface NumberChange { void apply(int value); }
    private interface IndexedNumberChange { void apply(int index, int value); }
    private interface StringChange { void apply(String value); }
    private void editTickets() {
        if (!document.isOfficiallySupportedVersion()) { unsupportedVersion(); return; }
        String[] labels = getResources().getStringArray(R.array.ticket_labels);
        java.util.function.IntSupplier[] readers = {
                document::normalTickets, document::rareTickets, document::platinumTickets, document::legendTickets
        };
        NumberChange[] changes = {document::setNormalTickets, document::setRareTickets, document::setPlatinumTickets, document::setLegendTickets};
        pages.liveMenu(R.string.tickets_title, () -> {
            String[] rows = labels.clone();
            for (int i = 0; i < readers.length; i++) {
                try { rows[i] = labels[i] + ": " + readers[i].getAsInt(); }
                catch (RuntimeException error) { rows[i] = getString(R.string.ticket_read_unavailable, labels[i]); }
            }
            return rows;
        }, index -> {
            if (index == readers.length) {
                document.rareTickets();
                tradeRareTickets();
            } else editNumberText(labels[index], readers[index].getAsInt(), changes[index]);
        });
    }
    private void tradeRareTickets() {
        EditText field=numberField(R.string.rare_trade_amount,"1");
        AppDialog dialog=new AppDialog(this);
        if (io.github.tuxkoh.bcsfe.core.GameVersions.singleRareTicketTrade(document.region(),document.gameVersion()))
            dialog.setMessage(R.string.rare_trade_jp_limit);
        dialog.setTitle(R.string.rare_trade_title).setView(dialogInput(field))
                .setNegativeButton(R.string.close,null)
                .setPositiveButton(android.R.string.ok,(d,w)->{
                    try {
                        document.tradeRareTickets(Integer.parseInt(field.getText().toString()));
                        persistApplied();
                        pages.refresh();
                    } catch(IllegalStateException e) {
                        Toast.makeText(this,R.string.storage_full,Toast.LENGTH_LONG).show();
                    } catch(Exception e) {
                        Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }
    private void editSeeds() {
        if(!document.hasItemProfile()){unsupportedVersion();return;}
        String[] labels=getResources().getStringArray(R.array.seed_labels);
        java.util.function.LongSupplier[] read = {document::rareSeed,document::normalSeed,document::eventSeed};
        LongChange[] changes = {document::setRareSeed,document::setNormalSeed,document::setEventSeed};
        pages.liveMenu(R.string.seeds_title, () -> {
            String[] rows = new String[labels.length+1];
            for (int i=0; i<labels.length; i++) rows[i]=labels[i]+": "+read[i].getAsLong();
            rows[labels.length]=getString(R.string.seed_get_action);
            return rows;
        }, i -> {
            if (i < labels.length) editLongText(labels[i],read[i].getAsLong(),changes[i]);
            else getSeedWizard();
        });
    }

    private void getSeedWizard() {
        if (document == null || !document.hasItemProfile()) { unsupportedVersion(); return; }
        if (seedRequestInFlight) { Toast.makeText(this, R.string.seed_api_busy, Toast.LENGTH_SHORT).show(); return; }
        EditText key = new EditText(this);
        key.setSingleLine(true);
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        key.setHint(R.string.seed_license_hint);
        AlertDialog licenseDialog = new AppDialog(this)
                .setTitle(R.string.seed_license_title)
                .setView(dialogInput(key))
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        licenseDialog.setOnShowListener(ignored -> licenseDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = key.getText().toString().trim();
            if (value.isEmpty()) {
                key.setError(getString(R.string.seed_license_required));
                return;
            }
            activeSeedLicenseKey = value;
            licenseDialog.dismiss();
            loadSeedPools();
        }));
        licenseDialog.setOnCancelListener(dialog -> activeSeedLicenseKey = null);
        licenseDialog.show();
    }

    private void loadSeedPools() {
        if (activeSeedLicenseKey == null || activeSeedLicenseKey.isEmpty()) return;
        SaveDocument source = document;
        String region = document.region().code();
        seedRequestInFlight = true;
        Toast.makeText(this, R.string.seed_loading_pools, Toast.LENGTH_SHORT).show();
        seedExecutor.execute(() -> {
            try {
                List<SeedApiClient.Pool> pools = SeedApiClient.fetchPools(BuildConfig.SEED_API_URL, region);
                runOnUiThread(() -> {
                    seedRequestInFlight = false;
                    if (activityActive() && document == source) showSeedPoolPicker(region, pools);
                    else activeSeedLicenseKey = null;
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    seedRequestInFlight = false;
                    activeSeedLicenseKey = null;
                    if (activityActive()) Toast.makeText(this, seedErrorMessage(error), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showSeedPoolPicker(String region, List<SeedApiClient.Pool> pools) {
        String[] rows = new String[pools.size()];
        for (int i = 0; i < rows.length; i++) {
            SeedApiClient.Pool pool = pools.get(i);
            rows[i] = pool.name + "\n" + pool.id;
        }
        new AppDialog(this).setTitle(R.string.seed_pool_title)
                .setItems(rows, (dialog, which) -> showSeedRollTargets(region, pools.get(which)))
                .setNegativeButton(R.string.close, null).show();
    }

    private void showSeedRollTargets(String region, SeedApiClient.Pool pool) {
        ArrayList<Integer> desired = new ArrayList<>();
        for (int i = 0; i < 10; i++) desired.add(-1);
        showSeedRollTargets(region, pool, desired);
    }

    private void showSeedRollTargets(String region, SeedApiClient.Pool pool, ArrayList<Integer> desired) {
        String[] rows = new String[desired.size()];
        for (int i = 0; i < desired.size(); i++) {
            rows[i] = getString(R.string.seed_roll_row, i + 1, seedCatLabel(desired.get(i), pool));
        }
        new AppDialog(this).setTitle(R.string.seed_roll_targets_title)
                .setItems(rows, (dialog, which) -> showSeedCatPicker(region, pool, desired, which))
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.seed_find_action, (dialog, which) -> findAndApplySeed(region, pool, desired))
                .show();
    }

    private void showSeedCatPicker(String region, SeedApiClient.Pool pool,
                                   ArrayList<Integer> desired, int roll) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(8), dp(24), 0);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(R.string.cat_search_hint);
        body.addView(search, new LinearLayout.LayoutParams(-1, dp(52)));
        ListView list = new ListView(this);
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        String[] names = getResources().getStringArray(switch(document.region()) {
            case EN -> R.array.cat_names_en;
            case JP -> R.array.cat_names_jp;
            case KR -> R.array.cat_names_kr;
            case TW -> R.array.cat_names_tw;
        });
        ArrayList<Integer> ids = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        Runnable filter = () -> {
            String query = normalizeSearch(search.getText().toString());
            ids.clear(); labels.clear(); adapter.clear();
            if (getString(R.string.seed_random).contains(query) || query.isEmpty()) {
                ids.add(-1); labels.add(getString(R.string.seed_random)); adapter.add(getString(R.string.seed_random));
            }
            for (int id : pool.catIds) {
                String name = id >= 0 && id < names.length ? names[id].split(" / ", -1)[0] : "";
                if (name.isEmpty()) name = getString(R.string.cat_number, id);
                String label = getString(R.string.cat_named_row, name, id);
                if (!query.isEmpty() && !normalizeSearch(label).contains(query)) continue;
                ids.add(id); labels.add(label); adapter.add(label);
            }
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { filter.run(); }
            public void afterTextChanged(Editable s) {}
        });
        AlertDialog picker = new AppDialog(this).setTitle(getString(R.string.seed_pick_title, roll + 1))
                .setView(body).setNegativeButton(R.string.back, (d,w) -> showSeedRollTargets(region, pool, desired))
                .setOnCancelListener(d -> showSeedRollTargets(region, pool, desired)).create();
        list.setOnItemClickListener((parent, view, position, itemId) -> {
            desired.set(roll, ids.get(position));
            picker.dismiss();
            showSeedRollTargets(region, pool, desired);
        });
        filter.run();
        picker.show();
        if (picker.getWindow() != null) picker.getWindow().setLayout(-1,
                (int)(getResources().getDisplayMetrics().heightPixels * .8f));
    }

    private String seedCatLabel(int id, SeedApiClient.Pool pool) {
        if (id < 0) return getString(R.string.seed_random);
        String[] names = getResources().getStringArray(switch(document.region()) {
            case EN -> R.array.cat_names_en;
            case JP -> R.array.cat_names_jp;
            case KR -> R.array.cat_names_kr;
            case TW -> R.array.cat_names_tw;
        });
        String name = id < names.length ? names[id].split(" / ", -1)[0] : "";
        return getString(R.string.cat_named_row, name.isEmpty() ? getString(R.string.cat_number, id) : name, id);
    }

    private void findAndApplySeed(String region, SeedApiClient.Pool pool, List<Integer> desired) {
        if (seedRequestInFlight) { Toast.makeText(this, R.string.seed_api_busy, Toast.LENGTH_SHORT).show(); return; }
        ArrayList<Integer> targets = new ArrayList<>(desired);
        SeedTargetAssessment assessment = SeedTargetAssessment.assess(pool.data, targets);
        if (assessment.kind == SeedTargetAssessment.Kind.IMPOSSIBLE) {
            new AppDialog(this).setTitle(R.string.seed_impossible_title).setMessage(R.string.seed_impossible_message)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> showSeedRollTargets(region, pool, targets)).show();
            return;
        }
        if (assessment.kind == SeedTargetAssessment.Kind.DIFFICULT) {
            new AppDialog(this).setTitle(R.string.seed_difficult_title).setMessage(R.string.seed_difficult_message)
                    .setNegativeButton(R.string.seed_adjust_targets, (dialog, which) -> showSeedRollTargets(region, pool, targets))
                    .setPositiveButton(R.string.seed_try_anyway, (dialog, which) -> startSeedCalculation(region, pool, targets)).show();
            return;
        }
        startSeedCalculation(region, pool, targets);
    }

    private void startSeedCalculation(String region, SeedApiClient.Pool pool, ArrayList<Integer> targets) {
        if (seedRequestInFlight || document == null || !activityActive()) return;
        SaveDocument source = document;
        seedRequestInFlight = true;
        AlertDialog progress = new AppDialog(this).setMessage(R.string.seed_calculating)
                .setCancelable(false).create();
        seedProgressDialog = progress;
        progress.show();
        String licenseKey = activeSeedLicenseKey;
        seedExecutor.execute(() -> {
            try {
                long seed = SeedApiClient.findSeed(BuildConfig.SEED_API_URL, region, pool.id, licenseKey, targets);
                runOnUiThread(() -> {
                    seedRequestInFlight = false;
                    activeSeedLicenseKey = null;
                    if (!activityActive()) return;
                    progress.dismiss();
                    seedProgressDialog = null;
                    if (document != source) return;
                    try {
                        document.setRareSeed(seed);
                        persistApplied();
                        pages.refresh();
                        Toast.makeText(this, getString(R.string.seed_found, seed), Toast.LENGTH_LONG).show();
                    } catch (Exception error) {
                        new AppDialog(this).setMessage(seedErrorMessage(error))
                                .setPositiveButton(android.R.string.ok, null).show();
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    seedRequestInFlight = false;
                    activeSeedLicenseKey = null;
                    if (!activityActive()) return;
                    progress.dismiss();
                    seedProgressDialog = null;
                    if (document != source) return;
                    new AppDialog(this).setMessage(seedErrorMessage(error))
                            .setPositiveButton(android.R.string.ok, (dialog, which) -> showSeedRollTargets(region, pool, targets)).show();
                });
            }
        });
    }

    private String seedErrorMessage(Exception error) {
        if (error instanceof SeedApiClient.Failure failure) {
            if ("LIMIT_REACHED".equals(failure.status)) return getString(R.string.seed_limit_reached);
            if ("NOT_FOUND".equals(failure.status)) return getString(R.string.seed_no_match);
            if ("BUSY".equals(failure.status)) return getString(R.string.seed_api_busy);
            if ("INVALID_KEY".equals(failure.status) || "KEY_REVOKED".equals(failure.status)) return getString(R.string.seed_license_invalid);
            if ("KEY_USED".equals(failure.status)) return getString(R.string.seed_license_used);
            if ("KEY_BUSY".equals(failure.status)) return getString(R.string.seed_license_busy);
        }
        if (error instanceof java.io.InterruptedIOException) return getString(R.string.seed_network_timeout);
        return getString(R.string.seed_api_failed, error.getMessage() == null ? "" : error.getMessage());
    }
    private void editAdvancedItems() {
        if (!document.hasItemProfile()) { unsupportedVersion(); return; }
        String[] labels = getResources().getStringArray(R.array.advanced_item_labels);
        java.util.function.IntSupplier[] readers = {document::platinumShards, document::np, document::leadership};
        NumberChange[] changes = {document::setPlatinumShards, document::setNp, document::setLeadership};
        pages.liveMenu(R.string.advanced_items_title, () -> {
            String[] rows = new String[readers.length];
            for (int i=0; i<rows.length; i++) rows[i] = labels[i] + ": " + readers[i].getAsInt();
            return rows;
        }, i -> editNumberText(labels[i], readers[i].getAsInt(), changes[i]));
    }
    private void unsupportedVersion() { new AppDialog(this).setMessage(R.string.unsupported_save_version).setPositiveButton(R.string.close, null).show(); }
    private void chooseConsumableGroup() {
        if (!document.hasItemProfile()) { unsupportedVersion(); return; }
        String[] groups=getResources().getStringArray(R.array.consumable_groups);
        pages.menu(R.string.consumables_title, groups, i -> {
            try {
                if(i==0)editArray(R.string.catseyes_title,R.string.catseye_label,document::catseyes,document::setCatseye);
                else if(i==1)editCatfruit();
                else editArray(R.string.catamins_title,R.string.catamin_label,document::catamins,document::setCatamin);
            } catch (RuntimeException error) {
                showFieldError(error);
            }
        });
    }
    private void editCatfruit() {
        try {
            String[] actions=getResources().getStringArray(R.array.catfruit_actions);
            pages.menu(R.string.catfruit_title, actions, index -> {
                try {
                    if(index==0)editArray(R.string.catfruit_title,R.string.catfruit_label,document::catfruit,document::setCatfruit);
                    else editNumberText(getString(R.string.catfruit_set_all_label),document.catfruit()[0],document::setAllCatfruit);
                } catch (RuntimeException error) {
                    showFieldError(error);
                }
            });
        } catch (RuntimeException error) {
            showFieldError(error);
        }
    }
    private void editBattleItems() {
        if (!document.hasItemProfile()) { unsupportedVersion(); return; }
        editArray(R.string.battle_items_title, R.string.battle_item_label, document::battleItems, document::setBattleItem);
    }
    private void editBattleItemsMenu() { String[] actions=getResources().getStringArray(R.array.battle_item_actions);pages.menu(R.string.battle_items_title, actions, i -> {if(i==0)editBattleItems();else editEndlessBattleItems();}); }
    private void editEndlessBattleItems() { String[] actions={getString(R.string.endless_one_action),getString(R.string.endless_all_action)};pages.menu(R.string.endless_duration_title, actions, i -> {if(i==0)requestIndex(R.string.battle_item_id_label,6,this::editEndlessBattleItem);else editEndlessDuration(-1);}); }
    private void editEndlessBattleItem(int index) { editEndlessDuration(index); }
    private void editEndlessDuration(int index) { EditText field=new EditText(this);field.setSingleLine(true);field.setHint(R.string.endless_duration_label);double current=index<0?0:document.endlessBattleDurationMinutes(index);field.setText(Double.isInfinite(current)?getString(R.string.infinity):Double.toString(current));new AppDialog(this).setTitle(R.string.endless_duration_title).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{String raw=field.getText().toString().trim();double minutes=raw.equalsIgnoreCase(getString(R.string.infinity))?Double.POSITIVE_INFINITY:Double.parseDouble(raw);if(index<0)for(int item=0;item<6;item++)document.setEndlessBattleDurationMinutes(item,minutes);else document.setEndlessBattleDurationMinutes(index,minutes);persistApplied();}catch(Exception e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void editOrbsAndMaterials() { String[] actions=getResources().getStringArray(R.array.orb_material_actions);pages.menu(R.string.orb_material_title, actions, i -> runFieldAction(()->{if(i==0)editTalentOrbs();else editBaseMaterials();})); }
    private void editTalentOrbs() { String[] actions=getResources().getStringArray(R.array.talent_orb_actions);pages.menu(R.string.talent_orbs_title, actions, i -> runFieldAction(()->{if(i==0)addTalentOrb();else if(i==3)chooseBatchOrbGrade();else if(document.talentOrbCount()==0)Toast.makeText(this,R.string.no_talent_orbs,Toast.LENGTH_SHORT).show();else if(i==1)chooseTalentOrb(false);else chooseTalentOrb(true);})); }
    private void chooseBatchOrbGrade() { String[] source=getResources().getStringArray(R.array.talent_orb_grades);String[] grades=java.util.Arrays.copyOf(source,source.length);grades[grades.length-1]=getString(R.string.talent_orb_all_grade);pages.menu(R.string.talent_orb_batch_grade_title, grades, choice -> editTalentOrbsAtGrade(choice==grades.length-1?-1:choice)); }
    private void editTalentOrbsAtGrade(int grade) { editNumberText(grade<0?getString(R.string.talent_orb_all_grade):getString(R.string.talent_orb_grade_label,getResources().getStringArray(R.array.talent_orb_grades)[grade]),0,v->document.setTalentOrbsAtGrade(grade,v)); }
    private void chooseTalentOrbGroup(int mode) { String[] groups=getResources().getStringArray(mode==0?R.array.talent_orb_grades:mode==1?R.array.talent_orb_attributes:R.array.talent_orb_effects);pages.menu(R.string.talent_orb_group_title, groups, g -> {if(mode==0&&g==groups.length-1){editAllTalentOrbs();return;}int[] attributeIds={0,1,2,3,4,5,6,7,11,-1};int expected=mode==1?attributeIds[g]:g;int count=document.talentOrbCount();ArrayList<Integer> selected=new ArrayList<>();for(int i=0;i<count;i++){int id=document.talentOrbId(i),key=mode==0?document.talentOrbGrade(id):mode==1?document.talentOrbAttribute(id):document.talentOrbEffect(id);if(key==expected)selected.add(i);}if(selected.isEmpty()){Toast.makeText(this,R.string.no_talent_orbs,Toast.LENGTH_SHORT).show();return;}editSelectedTalentOrbs(selected);}); }
    private void editSelectedTalentOrbs(ArrayList<Integer> selected) { editNumberText(getString(R.string.talent_orb_batch_label,selected.size()),document.talentOrbAmount(selected.get(0)),v->{for(int index:selected)document.setTalentOrbAmount(index,v);}); }
    private void editAllTalentOrbs() { editNumberText(getString(R.string.talent_orb_set_all),0,v->document.setTalentOrbsAtGrade(-1,v)); }
    private String orbLabel(int index) {
        int id = document.talentOrbId(index);
        String name = TalentOrbNames.name(document.region(), id);
        int amount = document.talentOrbAmount(index);
        return name == null ? getString(R.string.talent_orb_row, id, amount)
                : getString(R.string.talent_orb_named_row, name, id, amount);
    }

    private void chooseTalentOrb(boolean remove) {
        pages.liveMenu(R.string.talent_orbs_title, () -> {
            int count = document.talentOrbCount();
            String[] rows = new String[count+1];
            for (int i=0; i<count; i++) rows[i] = orbLabel(i);
            rows[count] = getString(R.string.talent_orb_set_all);
            return rows;
        }, i -> {
            if (i == document.talentOrbCount()) editAllTalentOrbs();
            else if (remove) {
                document.removeTalentOrb(i);
                persistApplied();
                pages.back();
            } else editNumberText(orbLabel(i),document.talentOrbAmount(i),v -> document.setTalentOrbAmount(i,v));
        });
    }
    private void addTalentOrb() { chooseOrbForAdd(0,-1,-1); }
    private void chooseOrbForAdd(int mode,int grade,int attribute) { if(mode==2){chooseOrbEffectForAdd(grade,attribute);return;}int array=mode==0?R.array.talent_orb_grades:R.array.talent_orb_attributes;String[] groups=getResources().getStringArray(array);if(mode==0)groups=java.util.Arrays.copyOf(groups,groups.length-1);pages.menu(mode==0?R.string.talent_orb_grade_title:R.string.talent_orb_attribute_title, groups, choice -> {if(mode==0)chooseOrbForAdd(1,choice,-1);else chooseOrbEffectForAdd(grade,new int[]{0,1,2,3,4,5,6,7,11,-1}[choice]);}); }
    private void chooseOrbEffectForAdd(int grade,int attribute) { String[] all=getResources().getStringArray(R.array.talent_orb_effects);ArrayList<Integer> effects=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();for(int effect=0;effect<all.length;effect++){for(int id:document.talentOrbCatalogIds(-1))if(document.talentOrbGrade(id)==grade&&document.talentOrbAttribute(id)==attribute&&document.talentOrbEffect(id)==effect){effects.add(effect);labels.add(all[effect]);break;}}if(effects.isEmpty()){Toast.makeText(this,R.string.no_matching_talent_orb,Toast.LENGTH_SHORT).show();return;}pages.menu(R.string.talent_orb_effect_title, labels.toArray(new String[0]), choice -> {int selected=-1;for(int id:document.talentOrbCatalogIds(-1))if(document.talentOrbGrade(id)==grade&&document.talentOrbAttribute(id)==attribute&&document.talentOrbEffect(id)==effects.get(choice)){selected=id;break;}final int orbId=selected;editNumberText(TalentOrbNames.name(document.region(),orbId),0,v->{document.addTalentOrb(orbId,v);persistApplied();});}); }
    private void editEventItems() { String[] actions=getResources().getStringArray(R.array.event_item_actions);pages.menu(R.string.event_items_title, actions, i -> {if(i==0)requestIndex(R.string.event_ticket_id_label,document.eventTicketCount(),id->editNumberText(getString(R.string.ticket_amount_label),document.eventTicket(id),v->document.setEventTicket(id,v)));else if(i==1)requestIndex(R.string.lucky_ticket_id_label,document.luckyTicketCount(),id->editNumberText(getString(R.string.ticket_amount_label),document.luckyTicket(id),v->document.setLuckyTicket(id,v)));else if(i==2)editTreasureGroup();else editSchemeItems();}); }
    private void editSchemeItems() { String[] actions=getResources().getStringArray(R.array.scheme_item_actions);pages.menu(R.string.scheme_items_title, actions, i -> editNumberText(getString(R.string.scheme_item_id_label),0,id->{if(i==0)document.addSchemeItem(id);else document.removeSchemeItem(id);})); }
    private void editCatForms() {
        if (!document.hasCatProfile()) { unsupportedVersion(); return; }
        pages.menu(R.string.forms_title, getResources().getTextArray(R.array.form_actions), index -> {
            try {
                switch (index) {
                    case 0 -> document.unlockTrueForms();
                    case 1 -> document.forceTrueForms();
                    case 2 -> document.removeTrueForms();
                    case 3 -> document.unlockFourthForms();
                    case 4 -> document.forceFourthForms();
                    case 5 -> document.removeFourthForms();
                }
                workingCopy=document.toBytes(); persistSession(); Toast.makeText(this,R.string.edit_applied,Toast.LENGTH_SHORT).show();
            } catch (UnsupportedOperationException e) { unsupportedVersion(); }
        });
    }
    private void editCats() {
        if(!document.hasCatProfile()){unsupportedVersion();return;}
        String[] actions=getResources().getStringArray(R.array.cat_editor_actions);
        android.text.SpannableString danger = new android.text.SpannableString(actions[2]);
        danger.setSpan(new android.text.style.ForegroundColorSpan(android.graphics.Color.rgb(186, 26, 26)),0,danger.length(),0);
        CharSequence[] styled = java.util.Arrays.copyOf(actions,actions.length,CharSequence[].class);
        styled[2] = danger;
        pages.menu(R.string.cats_title, styled, index -> {
            if(index==0) editCatById();
            else if(index==1)documentAction(document::unlockAllObtainableCats);
            else if(index==2)confirmUnlockAllCats();
            else if(index==3)documentAction(document::removeAllCats);
            else if(index==4)editCatLevelText(getString(R.string.all_cat_base_level),1,document::setAllCatBaseLevels,1,60);
            else if(index==5)editCatLevelText(getString(R.string.all_cat_plus_level),0,document::setAllCatPlusLevels,0,70);
            else if(index==6)confirmRemoveAllAbnormalCats();
            else confirmCatReset(-1);
        });
    }
    private void editCatById() {
        CatPicker.show(this, pages, document, this::normalizeSearch, this::editIndividualCat,
                (ids, names) -> new CatBatchEditor(this, pages, document, ids, names,
                        this::persistApplied, this::showFieldError).show());
    }

    private void confirmRemoveAllAbnormalCats() {
        boolean[] selected=CatPicker.abnormalSelection(this,document);
        int count=0;
        for(int id=0;id<selected.length;id++) if(selected[id] && document.catUnlocked(id)) count++;
        final int selectedCount=count;
        new AppDialog(this).setTitle(R.string.remove_abnormal_cats_title)
                .setMessage(getString(R.string.remove_abnormal_cats_confirm,selectedCount))
                .setNegativeButton(R.string.close,null)
                .setPositiveButton(R.string.cat_reset_action,(d,w)->documentAction(()->document.removeCats(selected))).show();
    }
    private void confirmUnlockAllCats() {
        new AppDialog(this).setTitle(R.string.cats_title).setMessage(R.string.unlock_all_cats_warning)
                .setNegativeButton(R.string.close,null).setPositiveButton(R.string.execute_anyway,(d,w)->runFieldAction(()->documentAction(document::unlockAllCats))).show();
    }
    private void editIndividualCat(int index,String title) {
        new IndividualCatEditor(this,pages,document,index,title,
                (label,current,change,minimum,maximum) ->
                        editCatLevelText(label,current,change::accept,minimum,maximum),
                () -> editTalents(index),
                this::persistApplied,this::showFieldError).show();
    }
    private void confirmCatReset(int cat) { int message=cat<0?R.string.cat_reset_all_confirm:R.string.cat_reset_confirm;new AppDialog(this).setTitle(R.string.cat_reset_title).setMessage(message).setNegativeButton(R.string.close,null).setPositiveButton(R.string.cat_reset_action,(d,w)->{if(cat<0)document.resetAllCats();else document.resetCat(cat);persistApplied();}).show(); }
    private void editCatExtras() {
        String[] actions=getResources().getStringArray(R.array.cat_extra_actions);
        pages.menu(R.string.cat_extras_title, actions, choice -> {
            if(choice>=2){runFieldAction(()->editAllCatExtras(choice));return;}
            requestIndex(R.string.cat_id_label,document.catCount(),index->{
                if(choice==0){document.setCatGuideCollected(index,!document.catGuideCollected(index));persistApplied();}
                else editTalents(index);
            });
        });
    }
    private void editAllCatExtras(int choice) { if(choice==2){document.setAllCatGuideCollected(true);persistApplied();}else if(choice==3){document.setAllCatGuideCollected(false);persistApplied();}else{document.maxAllCatTalents();persistApplied();} }
    private void documentAction(Runnable action) { action.run();persistApplied(); }
    private void editTalents(int cat) {
        if (document.catTalents(cat).isEmpty()) {
            Toast.makeText(this,R.string.no_talents,Toast.LENGTH_SHORT).show();
            return;
        }
        pages.liveMenu(R.string.talents_title, () -> {
            List<SaveDocument.TalentValue> talents = document.catTalents(cat);
            String[] rows = new String[talents.size()+1];
            for (int i=0; i<talents.size(); i++) {
                SaveDocument.TalentValue talent = talents.get(i);
                rows[i] = getString(R.string.talent_row, talent.id, talent.level, talent.maxLevel);
            }
            rows[talents.size()] = getString(R.string.max_all_talents);
            return rows;
        }, index -> {
            List<SaveDocument.TalentValue> talents = document.catTalents(cat);
            if (index == talents.size()) {
                document.maxCatTalents(cat);
                persistApplied();
                pages.refresh();
            } else {
                SaveDocument.TalentValue talent = talents.get(index);
                editNumberText(getString(R.string.talent_id,talent.id),talent.level,
                        value -> document.setCatTalentLevelById(cat,talent.id,value));
            }
        });
    }
    private void editSpecialSkills() {
        String[] names = getResources().getStringArray(R.array.special_skill_names);
        pages.liveMenu(R.string.special_skills_title, () -> {
            String[] rows = new String[document.specialSkillCount()];
            for (int i=0; i<rows.length; i++) rows[i] = getString(R.string.special_skill_row, names[i],
                    i+1, document.specialSkillBaseLevel(i), document.specialSkillPlusLevel(i));
            return rows;
        }, index -> {
            String[] labels = getResources().getStringArray(R.array.skill_level_labels);
            pages.liveMenu(names[index], () -> new String[]{
                    labels[0] + ": " + document.specialSkillBaseLevel(index),
                    labels[1] + ": " + document.specialSkillPlusLevel(index)
            }, level -> {
                if (level == 0) editCatLevelText(labels[0], document.specialSkillBaseLevel(index),
                        value -> document.setSpecialSkillBaseLevel(index,value), 1, document.specialSkillNormalBaseLimit(index));
                else editCatLevelText(labels[1], document.specialSkillPlusLevel(index),
                        value -> document.setSpecialSkillPlusLevel(index,value), 0, document.specialSkillNormalPlusLimit(index));
            });
        });
    }
    private void editStorageAndSkills() { String[] actions=getResources().getStringArray(R.array.storage_skill_actions);pages.menu(R.string.storage_skills_title, actions, i -> {if(i==0)addStorageItems(true);else if(i==1)addStorageItems(false);else if(i==2)removeStorageItem();else if(i==3){document.clearStorage();persistApplied();}else editSpecialSkills();}); }
    private void addStorageItems(boolean cats) { LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);EditText id=numberField(cats?R.string.cat_id_label:R.string.special_skill_id_label,"0");EditText quantity=numberField(R.string.storage_quantity_label,"1");form.addView(id);form.addView(quantity);new AppDialog(this).setTitle(cats?R.string.storage_add_cats:R.string.storage_add_skills).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{int itemId=Integer.parseInt(id.getText().toString()),amount=Integer.parseInt(quantity.getText().toString());if(cats)document.addStorageCats(itemId,amount);else document.addStorageSpecialSkills(itemId,amount);persistApplied();}catch(IllegalStateException e){Toast.makeText(this,R.string.storage_full,Toast.LENGTH_LONG).show();}catch(Exception e){showFieldError();}}).show(); }
    private void removeStorageItem() { int count=document.occupiedStorageCount();if(count==0){Toast.makeText(this,R.string.storage_empty,Toast.LENGTH_SHORT).show();return;}String[] rows=new String[count];for(int i=0;i<count;i++){int slot=document.occupiedStorageSlot(i);rows[i]=getString(R.string.storage_item_row,document.storageItemType(slot),document.storageItemId(slot));}new AppDialog(this).setTitle(R.string.storage_remove).setItems(rows,(d,i)->{document.removeOccupiedStorageItem(i);persistApplied();}).setNegativeButton(R.string.close,null).show(); }
    private void editCrashFixes() { String[] actions=getResources().getStringArray(R.array.crash_fix_actions);pages.menu(R.string.fix_title, actions, i -> {if(i==0)document.fixGamatotoCrash();else if(i==1)document.fixOtotoValues();else document.fixTimeErrors(System.currentTimeMillis()/1000L);persistApplied();}); }
    private void editMenuFixes() { String[] actions=getResources().getStringArray(R.array.menu_fix_actions);pages.menu(R.string.fix_title, actions, i -> {if(i==0)document.unlockEquipMenu();else document.fixOfficerPass();persistApplied();}); }
    private void editOtherGuide() {
        String[] actions=getResources().getStringArray(R.array.other_guide_actions);
        pages.menu(R.string.other_guide_title, actions, index -> {
            if(index==0)editPlayTime();
            else if(index==1)requestEnemyGuideId(id->{document.setEnemyGuideUnlocked(id,!document.enemyGuideUnlocked(id));persistApplied();});
            else {document.setAllEnemyGuide(index==2);persistApplied();}
        });
    }
    private void editPlayTime() { LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);EditText hours=numberField(R.string.playtime_hours_label,Integer.toString(document.playTimeHours()));EditText minutes=numberField(R.string.playtime_minutes_label,Integer.toString(document.playTimeMinutesPart()));EditText seconds=numberField(R.string.playtime_seconds_label,Integer.toString(document.playTimeSecondsPart()));form.addView(hours);form.addView(minutes);form.addView(seconds);new AppDialog(this).setTitle(R.string.playtime_title).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{document.setPlayTimeComponents(Integer.parseInt(hours.getText().toString()),Integer.parseInt(minutes.getText().toString()),Integer.parseInt(seconds.getText().toString()));persistApplied();}catch(Exception e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void editRewards() {
        String[] actions=getResources().getStringArray(R.array.reward_actions);
        pages.menu(R.string.rewards_title, actions, index -> {
            if(index<2)requestIndex(R.string.reward_id_label,document.knownUserRankRewardCount(),id->{try{document.setEligibleUserRankRewardClaimed(id,index==0);persistApplied();}catch(IllegalArgumentException error){Toast.makeText(this,R.string.reward_not_unlocked,Toast.LENGTH_LONG).show();}});
            else if(index==2) {document.fixUserRankRewards();persistApplied();}
            else if(index==3)clearRankNotifications();
            else new AppDialog(this).setTitle(R.string.reward_mark_all_title).setMessage(R.string.reward_mark_all_message)
                    .setNegativeButton(R.string.close,null).setPositiveButton(R.string.reward_mark_all_action,(dialog,which)->runFieldAction(()->{
                        int changed=document.markAllEligibleUserRankRewardsClaimed();
                        persistApplied();
                        Toast.makeText(this,getString(R.string.reward_mark_all_result,changed),Toast.LENGTH_LONG).show();
                    })).show();
        });
    }
    private void editStory() {
        String[] actions=getResources().getStringArray(R.array.story_actions);
        pages.menu(R.string.story_title, actions, choice -> {
            if(choice==0){document.clearTutorial();persistApplied();}
            else if(choice==1){for(int chapter=0;chapter<document.storyChapterCount();chapter++)document.clearStoryChapter(chapter,true);persistApplied();}
            else if(choice==6)chooseStoryChapter(chapter->stageProgressEditor().showStory(chapter));
            else if(choice==5){document.enableFilibusterStage(new java.util.Random().nextInt(48));persistApplied();}
            else chooseStoryChapter(chapter->{
                if(choice==2)requestIndex(R.string.stage_id_label,document.storyStageCount(),stage->editNumberText(getString(R.string.clear_times_label),document.storyClearTimes(chapter,stage),v->document.setStoryClearTimes(chapter,stage,v)));
                else {document.clearStoryChapter(chapter,choice==3);persistApplied();}
            });
        });
    }
    private void editTreasuresAndAku() {
        reloadTreasureDocument();
        String[] actions=getResources().getStringArray(R.array.treasure_aku_actions);
        pages.menu(R.string.treasure_aku_title, actions, choice -> runFieldAction(()->{
            if(choice<2)chooseStoryChapter(chapter->{
                if(choice==0)requestIndex(R.string.stage_id_label,document.storyStageCount(),stage->chooseTreasureGrade(document.storyTreasure(chapter,stage),v->document.setStoryTreasure(chapter,stage,v)));
                else chooseTreasureGrade(storyChapterTreasureGrade(chapter),v->document.setStoryChapterTreasures(chapter,v));
            }); else if(choice==2){for(int chapter=0;chapter<document.storyChapterCount();chapter++)document.setStoryChapterTreasures(chapter,3);persistApplied();}else if(choice==3)editOutbreaks();else if(choice==4){document.unlockAkuRealm();persistApplied();}else editAkuProgress();
        }));
    }
    private void reloadTreasureDocument() {
        if(document==null||workingCopy==null)return;
        try {
            if(sessionId!=null){
                SessionStore.Session latest=sessionStore.load(sessionId);
                if(latest!=null){workingCopy=latest.save;document=SaveDocument.open(workingCopy);return;}
            }
            document=SaveDocument.open(workingCopy);
        }
        catch (RuntimeException error) { showFieldError(error); }
        catch (Exception error) { showFieldError(error); }
    }
    private int storyChapterTreasureGrade(int chapter) {
        int first=document.storyTreasure(chapter,0);
        for(int stage=1;stage<document.storyStageCount();stage++)
            if(document.storyTreasure(chapter,stage)!=first)return -1;
        return first;
    }
    private void chooseTreasureGrade(int current, NumberChange change) {
        String[] grades=getResources().getStringArray(R.array.treasure_grades);
        final int[] selected={current>=0&&current<grades.length?current:-1};
        final android.widget.Button[] confirmButton={null};
        AlertDialog dialog=new AppDialog(this).setTitle(R.string.treasure_grade_label)
                .setSingleChoiceItems(grades, selected[0], (window, which)->{
                    selected[0]=which;
                    if(confirmButton[0]!=null)confirmButton[0].setEnabled(true);
                })
                .setNegativeButton(R.string.close,null)
                .setPositiveButton(android.R.string.ok,null).create();
        dialog.setOnShowListener(ignored -> {
            android.widget.Button confirm=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton[0]=confirm;
            confirm.setEnabled(selected[0]>=0);
            confirm.setOnClickListener(view -> {
                if(selected[0]<0)return;
                try { change.apply(selected[0]); persistApplied(); dialog.dismiss(); }
                catch (RuntimeException error) { showFieldError(error); }
            });
        });
        dialog.show();
    }
    private void chooseStoryChapter(IndexChange change) {
        String[] names=getResources().getStringArray(R.array.story_chapter_names);
        int count=Math.min(document.storyChapterCount(),names.length);
        String[] shown=Arrays.copyOf(names,count);
        pages.menu(R.string.chapter_id_label, shown, chapter -> change.apply(chapter));
    }
    private void editOutbreaks() {
        String[] chapters = new String[document.outbreakChapterCount()];
        for (int i=0; i<chapters.length; i++)
            chapters[i] = getString(R.string.outbreak_chapter_row,document.outbreakChapterId(i),document.outbreakStageCount(i));
        pages.menu(R.string.outbreak_chapter_label, chapters, chapter -> {
            String title = getString(R.string.outbreak_chapter_title,document.outbreakChapterId(chapter));
            pages.menu(title, getResources().getTextArray(R.array.outbreak_actions), action -> {
                if (action == 0) editOutbreakStage(chapter);
                else { document.setOutbreakChapterCleared(chapter,action==1); persistApplied(); }
            });
        });
    }

    private void editOutbreakStage(int chapter) {
        pages.liveMenu(R.string.outbreak_stage_label, () -> {
            String[] rows = new String[document.outbreakStageCount(chapter)];
            for (int i=0; i<rows.length; i++) rows[i] = getString(R.string.outbreak_stage_row,
                    document.outbreakStageId(chapter,i),
                    getString(document.outbreakCleared(chapter,i) ? R.string.state_cleared : R.string.state_uncleared));
            return rows;
        }, stage -> {
            document.setOutbreakCleared(chapter,stage,!document.outbreakCleared(chapter,stage));
            persistApplied();
            pages.refresh();
        });
    }
    private void editAkuProgress() {
        if(document.akuChapterCount()==0||document.akuStarCount()==0){Toast.makeText(this,R.string.no_aku_data,Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);EditText progress=numberField(R.string.aku_progress_label,"0");EditText clears=numberField(R.string.clear_times_label,"1");form.addView(progress);form.addView(clears);
        new AppDialog(this).setTitle(R.string.aku_title).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{document.setAkuProgress(Integer.parseInt(progress.getText().toString()),Integer.parseInt(clears.getText().toString()));persistApplied();}catch(Exception e){showFieldError(e);}}).show();
    }
    private void editMissions() {
        int[] ids=document.missionIds();String[] actions=getResources().getStringArray(R.array.mission_actions);
        pages.menu(getString(R.string.missions_title,ids.length), actions, choice -> requestMissionId(ids,id->{document.setMissionCompletion(id,choice==0?2:choice==1?4:0);persistApplied();}));
    }
    private void editChallengeAndDojo() {
        String[] choices=getResources().getStringArray(R.array.challenge_actions);
        pages.menu(R.string.challenge_dojo_title, choices, index -> {
            if(index==0)editNumber(R.string.challenge_score_label,document.challengeScore(),document::setChallengeScore);
            else if(index==1)editNumber(R.string.dojo_score_label,document.dojoScore(),document::setDojoScore);
            else if(index==2)editTimedScore();
            else editStageMap(SaveDocument.StageMap.DOJO,choices[index]);
        });
    }
    private void editTimedScore() { requestIndex(R.string.chapter_id_label,document.timedScoreChapterCount(),chapter->requestIndex(R.string.stage_id_label,document.timedScoreStageCount(),stage->editNumberText(getString(R.string.timed_score_label),document.timedScore(chapter,stage),v->document.setTimedScore(chapter,stage,v)))); }
    private void editEnigmaAndGauntlets() { String[] actions=getResources().getStringArray(R.array.enigma_gauntlet_actions);pages.menu(R.string.enigma_gauntlet_title, actions, i -> {if(i==0)editNumberText(actions[i],0,id->document.addActiveEnigmaStage(id,System.currentTimeMillis()/1000L));else if(i==1){document.clearActiveEnigmaStages();persistApplied();}else if(i==2)editStageMap(SaveDocument.StageMap.GAUNTLETS,actions[i]);else if(i==3)editStageMap(SaveDocument.StageMap.COLLAB_GAUNTLETS,actions[i]);else editStageMap(SaveDocument.StageMap.ENIGMA_CLEARS,actions[i]);}); }
    private EditText numberField(int hint,String value) { EditText field=new EditText(this);field.setHint(hint);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);field.setText(value);return field; }
    private void editMapChoice(SaveDocument.StageMap[] maps,int namesResource) {
        String[] names=getResources().getStringArray(namesResource);
        pages.menu(R.string.map_editor_title, names, index -> runFieldAction(()->editStageMap(maps[index],names[index])));
    }
    private void editEventMaps() {
        String[] names=getResources().getStringArray(R.array.event_map_types);
        int[] first={1,0,0},last={48,435,272},storageType={0,1,2};
        pages.menu(R.string.event_maps_name, names, index -> chooseStageMapScope(SaveDocument.StageMap.EVENT,names[index],first[index],last[index],storageType[index]*500));
    }
    private void editStageMap(SaveDocument.StageMap type,String name) {
        int maps=document.stageMapCount(type);if(maps==0){Toast.makeText(this,R.string.no_map_data,Toast.LENGTH_SHORT).show();return;}
        chooseStageMapScope(type,name,0,maps-1,0);
    }
    private void chooseStageMapScope(SaveDocument.StageMap type,String name,int min,int max,int mapBase) {
        if(max<min){Toast.makeText(this,R.string.no_map_data,Toast.LENGTH_SHORT).show();return;}
        String[] actions=getResources().getStringArray(R.array.map_scope_actions);
        pages.menu(name, actions, choice -> {
            if(choice==0)requestNumberRange(R.string.map_id_label,min,max,id->editStageMapAt(type,mapBase+id,name));
            else if(choice==1)editStageMapBatch(type,name,min,max,mapBase);
            else if(choice==2)chooseBatchCrownCount(type,name,mapBase+min,mapBase+max);
            else runFieldAction(()->stageProgressEditor().showMaps(type,name,min,max,mapBase));
        });
    }
    private void editStageMapAt(SaveDocument.StageMap type,int map,String name) {
            String[] actions=getResources().getStringArray(R.array.stage_map_actions);
            pages.menu(name, actions, choice -> {
                if(choice==0)requestIndex(R.string.star_id_label,document.stageMapStarCount(type,map),star->requestIndex(R.string.stage_id_label,document.stageMapStageCount(type,map,star),stage->editNumberText(getString(R.string.clear_times_label),document.stageMapClearTimes(type,map,star,stage),v->document.setStageMapClearTimes(type,map,star,stage,v))));
                else if(choice==1)chooseMapCrownCount(type,map,name);
                else if(choice==2)runFieldAction(()->{if(usesExpandedCrownRange(type,map))document.clearStageMap(type,map,false,document.stageMapMaxStarCount(type,map));else document.clearStageMap(type,map,false);persistApplied();});
                else stageProgressEditor().showMap(type,map,name);
            });
    }
    private StageProgressEditor stageProgressEditor() {
        return new StageProgressEditor(this,pages,document,(title,current,change)->
                editNumberText(title,current,change::accept,false,0,65535,false,R.string.stage_zero_clear_hint),
                this::persistApplied,this::showFieldError);
    }
    private boolean usesExpandedCrownRange(SaveDocument.StageMap type,int map) { return type==SaveDocument.StageMap.UNCANNY||(type==SaveDocument.StageMap.EVENT&&map>=1&&map<=48); }
    private int completionCrownLimit(SaveDocument.StageMap type,int map) {
        if(usesExpandedCrownRange(type,map))return document.stageMapMaxStarCount(type,map);
        return document.stageMapStarCount(type,map);
    }
    private void chooseMapCrownCount(SaveDocument.StageMap type,int map,String name) {
        int maximum;
        try { maximum=completionCrownLimit(type,map); } catch(RuntimeException error){showFieldError(error);return;}
        if(maximum<=0){Toast.makeText(this,R.string.no_map_data,Toast.LENGTH_SHORT).show();return;}
        String[] options=new String[maximum];for(int i=0;i<maximum;i++)options[i]=getString(R.string.crown_count_option,i+1);
        new AppDialog(this).setTitle(getString(R.string.crown_count_title)+" · "+name).setItems(options,(d,index)->runFieldAction(()->{document.clearStageMap(type,map,true,index+1);persistApplied();})).setNegativeButton(R.string.close,null).show();
    }
    private void editStageMapBatch(SaveDocument.StageMap type,String name,int min,int max,int mapBase) {
        String[] actions=getResources().getStringArray(R.array.stage_map_batch_actions);
        pages.menu(getString(R.string.batch_map_title,name), actions, choice -> requestBatchMapRange(name,min,max,(first,last)->{
            int actualFirst=mapBase+first,actualLast=mapBase+last;
            if(choice==0)chooseBatchCrownCount(type,name,actualFirst,actualLast);
            else runFieldAction(()->{if(usesExpandedCrownRange(type,actualFirst)){int crowns=completionCrownRangeLimit(type,actualFirst,actualLast);document.clearStageMaps(type,actualFirst,actualLast,false,crowns);}else document.clearStageMaps(type,actualFirst,actualLast,false);persistApplied();});
        }));
    }
    private interface MapRangeChange { void apply(int first,int last); }
    private void requestBatchMapRange(String name,int min,int max,MapRangeChange change) {
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);
        EditText first=numberField(R.string.batch_start_map,Integer.toString(min));EditText last=numberField(R.string.batch_end_map,Integer.toString(max));form.addView(first);form.addView(last);
        new AppDialog(this).setTitle(getString(R.string.batch_map_title,name)).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{
            try { int from=Integer.parseInt(first.getText().toString().trim()),to=Integer.parseInt(last.getText().toString().trim());if(from<min||to>max||from>to)throw new NumberFormatException();change.apply(from,to); }
            catch(NumberFormatException error){Toast.makeText(this,R.string.invalid_map_range,Toast.LENGTH_SHORT).show();}
            catch(RuntimeException error){showFieldError(error);}
        }).show();
    }
    private void chooseBatchCrownCount(SaveDocument.StageMap type,String name,int firstMap,int lastMap) {
        int maximum;
        try { maximum=completionCrownRangeLimit(type,firstMap,lastMap); }
        catch(RuntimeException error){showFieldError(error);return;}
        if(maximum<=0){Toast.makeText(this,R.string.no_batch_map_data,Toast.LENGTH_SHORT).show();return;}
        String[] options=new String[maximum];for(int i=0;i<maximum;i++)options[i]=getString(R.string.crown_count_option,i+1);
        new AppDialog(this).setTitle(getString(R.string.crown_count_title)+" · "+name).setItems(options,(d,index)->runFieldAction(()->{if(type==SaveDocument.StageMap.ZERO_LEGENDS)document.clearStageMapsUpToConfiguredCrowns(type,firstMap,lastMap,true,index+1);else document.clearStageMaps(type,firstMap,lastMap,true,index+1);persistApplied();})).setNegativeButton(R.string.close,null).show();
    }
    private int completionCrownRangeLimit(SaveDocument.StageMap type,int firstMap,int lastMap) {
        if(type==SaveDocument.StageMap.ZERO_LEGENDS){int maximum=0;for(int map=firstMap;map<=lastMap;map++)maximum=Math.max(maximum,completionCrownLimit(type,map));return maximum;}
        int maximum=16;for(int map=firstMap;map<=lastMap;map++)maximum=Math.min(maximum,completionCrownLimit(type,map));return maximum;
    }
    private void editGamatoto() {
        String[] actions=getResources().getStringArray(R.array.gamatoto_actions);
        pages.menu(R.string.gamatoto_title, actions, index -> runFieldAction(()->{
            if(index==0)editNumber(R.string.gamatoto_level_label,document.gamatotoLevel(),document::setGamatotoLevel);
            else if(index==1)editNumber(R.string.gamatoto_xp_label,document.gamatotoXp(),document::setGamatotoXp);
            else editGamatotoHelpers();
        }));
    }
    private void editGamatotoHelpers() { int[] current=document.gamatotoHelperRarityAmounts();String[] names=getResources().getStringArray(R.array.gamatoto_helper_rarities);LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);EditText[] fields=new EditText[names.length];for(int i=0;i<names.length;i++){fields[i]=numberField(R.string.helper_amount_label,Integer.toString(current[i]));fields[i].setHint(names[i]);form.addView(fields[i]);}new AppDialog(this).setTitle(R.string.gamatoto_helpers_title).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{int[] amounts=new int[fields.length];for(int i=0;i<fields.length;i++)amounts[i]=Integer.parseInt(fields[i].getText().toString());document.setGamatotoHelperRarityAmounts(amounts);persistApplied();}catch(Exception e){Toast.makeText(this,R.string.invalid_helper_amounts,Toast.LENGTH_LONG).show();}}).show(); }
    private void editOtoto() {
        String[] actions=getResources().getStringArray(R.array.ototo_actions);
        pages.menu(R.string.ototo_title, actions, index -> runFieldAction(()->{
            if(index==0)editBaseMaterials();
            else if(index==1)editNumber(R.string.engineers_label,document.ototoEngineers(),document::setOtotoEngineers);
            else if(index==2)editCannon();
            else { document.maxAllCannons(); persistApplied(); }
        }));
    }
    private void editBaseMaterials() {
        int count = document.baseMaterialCount();
        String[] names = getResources().getStringArray(R.array.base_material_names);
        pages.liveMenu(R.string.material_amount_label, () -> {
            String[] rows = new String[count+1];
            for (int i=0; i<count; i++) {
                String name = i<names.length ? names[i] : getString(R.string.material_id_label)+" "+i;
                rows[i] = getString(R.string.material_row,name,i,document.baseMaterial(i));
            }
            rows[count] = getString(R.string.material_set_all);
            return rows;
        }, index -> {
            if (index == count) editNumberText(getString(R.string.material_set_all),document.baseMaterial(0),
                    value -> { for (int i=0; i<count; i++) document.setBaseMaterial(i,value); });
            else editNumberText(index<names.length ? names[index] : getString(R.string.material_id_label)+" "+index,
                    document.baseMaterial(index), value -> document.setBaseMaterial(index,value));
        });
    }

    private void editCannon() {
        String[] names = getResources().getStringArray(R.array.cannon_names);
        String[] levels = getResources().getStringArray(R.array.cannon_development_names);
        pages.liveMenu(R.string.cannons_title, () -> {
            String[] rows = new String[document.cannonCount()];
            for (int i=0; i<rows.length; i++) {
                int id = document.cannonId(i), level = document.cannonDevelopment(i);
                String name = id>=0 && id<names.length ? names[id] : getString(R.string.cannons_title);
                String rank = level>=0 && level<levels.length ? levels[level] : Integer.toString(level);
                rows[i] = id==0 ? getString(R.string.cannon_row_parts,name,id) : getString(R.string.cannon_row,name,id,rank);
            }
            return rows;
        }, index -> {
            int id = document.cannonId(index);
            editCannonParts(index, id, id>=0 && id<names.length ? names[id] : getString(R.string.cannons_title));
        });
    }

    private void editCannonParts(int index, int id, String title) {
        int offset = id==0 ? 0 : 1;
        String[] names = getResources().getStringArray(R.array.cannon_part_names);
        String[] parts = new String[document.cannonPartCount(index)];
        for (int p=0; p<parts.length; p++) {
            int key = id==0 ? 0 : 1+(id-1)*3+p;
            parts[p] = key>=0 && key<names.length ? names[key] : getString(R.string.cannon_development_label);
        }
        pages.liveMenu(title, () -> {
            String[] rows = new String[parts.length+offset];
            if (offset!=0) rows[0] = getString(R.string.cannon_development_label);
            for (int p=0; p<parts.length; p++) rows[p+offset] = getString(R.string.cannon_part_row,
                    parts[p],p,document.cannonPartLevel(index,p)+(p==0 ? 1 : 0));
            return rows;
        }, choice -> {
            int part = choice-offset;
            if (part<0) editNumberText(getString(R.string.cannon_development_label),document.cannonDevelopment(index),
                    value -> document.setCannonDevelopment(index,value));
            else {
                int adjustment = part==0 ? 1 : 0;
                editNumberText(getString(R.string.cannon_part_label,parts[part],part),
                        document.cannonPartLevel(index,part)+adjustment,
                        value -> document.setCannonPartLevel(index,part,value-adjustment));
            }
        });
    }
    private void editCatShrine() {
        String[] actions=getResources().getStringArray(R.array.shrine_actions);
        pages.menu(R.string.shrine_title, actions, index -> {
            if(index==0)editNumber(R.string.shrine_level_label,document.catShrineLevel(),document::setCatShrineLevel);
            else if(index==1)editLong(R.string.shrine_xp_label,document.catShrineXp(),document::setCatShrineXp);
            else {document.setCatShrineGone(index==3);persistApplied();}
        });
    }
    private void editLineups() { editNumber(R.string.unlocked_lineups_label,document.unlockedLineups(),document::setUnlockedLineups); }
    private void editLineupsAndGambling() { String[] actions=getResources().getStringArray(R.array.lineup_gambling_actions);pages.menu(R.string.lineup_gambling_title, actions, i -> {if(i==0)editLineups();else{document.resetGambling(SaveDocument.GamblingTable.WILDCAT_SLOTS);document.resetGambling(SaveDocument.GamblingTable.CAT_SCRATCHER);persistApplied();}}); }
    private void editGambling() { String[] tables=getResources().getStringArray(R.array.gambling_tables);pages.menu(R.string.gambling_title, tables, i -> editGamblingTable(i==0?SaveDocument.GamblingTable.WILDCAT_SLOTS:SaveDocument.GamblingTable.CAT_SCRATCHER,tables[i])); }
    private void editGamblingTable(SaveDocument.GamblingTable type,String titleText) { String[] actions=getResources().getStringArray(R.array.gambling_actions);pages.menu(titleText, actions, i -> {if(i==0)addGamblingStart(type);else if(i==1)chooseGamblingStart(type,false);else if(i==2)chooseGamblingStart(type,true);else{document.resetGambling(type);persistApplied();}}); }
    private void addGamblingStart(SaveDocument.GamblingTable type) { LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(24),dp(8),dp(24),0);EditText id=numberField(R.string.gambling_event_id,"0");EditText date=numberField(R.string.gambling_date_label,"20260101");form.addView(id);form.addView(date);new AppDialog(this).setTitle(R.string.gambling_add).setView(form).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{document.addGamblingStart(type,Integer.parseInt(id.getText().toString()),Integer.parseInt(date.getText().toString()));persistApplied();}catch(Exception e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void chooseGamblingStart(SaveDocument.GamblingTable type,boolean remove) { int count=document.gamblingStartCount(type);if(count==0){Toast.makeText(this,R.string.no_gambling_records,Toast.LENGTH_SHORT).show();return;}String[] rows=new String[count];for(int i=0;i<count;i++)rows[i]=getString(R.string.gambling_row,document.gamblingStartKey(type,i),document.gamblingStartDate(type,i));new AppDialog(this).setTitle(R.string.gambling_title).setItems(rows,(d,i)->{if(remove){document.removeGamblingStart(type,i);persistApplied();}else editNumberText(rows[i],document.gamblingStartDate(type,i),v->document.setGamblingStartDate(type,i,v));}).setNegativeButton(R.string.close,null).show(); }
    private void editPassAndRestart() { String[] actions=getResources().getStringArray(R.array.pass_restart_actions);pages.menu(R.string.pass_restart_title, actions, i -> {if(i==0)editNumberText(actions[i],Math.max(1,document.goldPassOfficerId()),v->document.grantGoldPass(v,System.currentTimeMillis()/1000L,30));else if(i==1){document.removeGoldPass();persistApplied();}else{document.setRestartPackState(1);persistApplied();}}); }
    private interface LongChange { void apply(long value); }
    private void editLong(int title,long current,LongChange change) { EditText field=new EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText(String.valueOf(current));new AppDialog(this).setTitle(title).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{change.apply(Long.parseLong(field.getText().toString()));workingCopy=document.toBytes();persistSession(false,getString(title));}catch(NumberFormatException e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void editLongText(String title,long current,LongChange change) { EditText field=new EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);field.setText(String.valueOf(current));new AppDialog(this).setTitle(title).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{change.apply(Long.parseLong(field.getText().toString()));workingCopy=document.toBytes();persistSession(false,title);pages.refresh();}catch(NumberFormatException e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void requestMissionId(int[] ids,IndexChange change) { EditText field=new EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setHint(R.string.mission_id_hint);new AppDialog(this).setTitle(R.string.mission_id_label).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{int id=Integer.parseInt(field.getText().toString());boolean found=false;for(int value:ids)if(value==id){found=true;break;}if(!found)throw new NumberFormatException();change.apply(id);}catch(NumberFormatException e){Toast.makeText(this,R.string.invalid_mission_id,Toast.LENGTH_SHORT).show();}}).show(); }
    private void requestEnemyGuideId(IndexChange change) { EditText field=new EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setHint(getString(R.string.enemy_id_hint,2,document.enemyGuideCount()+1));new AppDialog(this).setTitle(R.string.enemy_id_label).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{int displayed=Integer.parseInt(field.getText().toString());if(displayed<2||displayed>document.enemyGuideCount()+1)throw new NumberFormatException();change.apply(displayed-2);}catch(NumberFormatException e){Toast.makeText(this,R.string.invalid_number,Toast.LENGTH_SHORT).show();}}).show(); }
    private void runFieldAction(Runnable action) { try{action.run();}catch(RuntimeException error){showFieldError(error);} }
    private interface IndexChange { void apply(int index); }
    private void requestIndex(int title, int count, IndexChange change) {
        if (count <= 0) { showFieldError(); return; }
        requestNumberRange(title,0,count-1,change);
    }

    private void requestNumberRange(int title, int min, int max, IndexChange change) {
        String path = pages.currentPath();
        EditText field = new EditText(this);
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setHint(getString(R.string.number_range,min,max));
        AlertDialog dialog = new AppDialog(this).setTitle(title).setView(dialogInput(field))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                int value = Integer.parseInt(field.getText().toString());
                if (value<min || value>max) throw new NumberFormatException();
                dialog.dismiss();
                pages.select(path+"-"+value, () -> change.apply(value));
            } catch (NumberFormatException error) { field.setError(getString(R.string.number_range,min,max)); }
        });
    }
    private void persistApplied() { workingCopy=document.toBytes();persistSession(false,getString(R.string.history_batch_edit));Toast.makeText(this,R.string.edit_applied,Toast.LENGTH_SHORT).show(); }
    private void editTreasureGroup() {
        if (!document.hasItemProfile()) { unsupportedVersion(); return; }
        String[] groups=getResources().getStringArray(R.array.treasure_groups);
        pages.menu(R.string.treasure_items_title, groups, i -> {
            if(i==0)editArray(R.string.treasure_chests_title,R.string.treasure_chest_label,document::treasureChests,document::setTreasureChest);
            else editNumber(R.string.hundred_million_ticket_label,document.hundredMillionTicket(),document::setHundredMillionTicket);
        });
    }
    private void editArray(int title, int itemLabel, java.util.function.Supplier<int[]> read, IndexedNumberChange change) {
        if (!document.hasItemProfile()) { unsupportedVersion(); return; }
        pages.liveMenu(title, () -> {
            int[] values = read.get();
            String[] rows = new String[values.length];
            for (int i=0; i<values.length; i++) rows[i] = itemName(title,i,itemLabel)+" (ID "+i+"): "+values[i];
            return rows;
        }, index -> editNumberText(itemName(title,index,itemLabel)+" (ID "+index+")",
                read.get()[index], value -> change.apply(index,value)));
    }
    private String itemName(int title,int index,int fallback) { int array=title==R.string.battle_items_title?R.array.battle_item_names:title==R.string.catseyes_title?R.array.catseye_names:title==R.string.catfruit_title?R.array.catfruit_names:title==R.string.catamins_title?R.array.catamin_names:0;if(array!=0){String[] names=getResources().getStringArray(array);if(index<names.length)return names[index];}return getString(fallback,index+1); }
    private void editNumber(int label, int current, NumberChange change) {
        editNumberText(getString(label), current, change);
    }
    private void editNumberText(String label, int current, NumberChange change) {
        editNumberText(label, current, change, true);
    }
    private void editNumberText(String label, int current, NumberChange change, boolean safetyCheck) {
        editNumberText(label,current,change,safetyCheck,unsafeMinimum(label),unsafeMaximum(label),false);
    }
    private void editCatLevelText(String label,int current,NumberChange change,int minimum,int maximum) {
        editNumberText(label,current,change,true,minimum,maximum,true);
    }
    private void editNumberText(String label,int current,NumberChange change,boolean safetyCheck,int minimum,int maximum,boolean catLevel) {
        editNumberText(label,current,change,safetyCheck,minimum,maximum,catLevel,0);
    }
    private void editNumberText(String label,int current,NumberChange change,boolean safetyCheck,int minimum,int maximum,boolean catLevel,int message) {
        int warning = catLevel ? R.string.unsafe_cat_level_warning : R.string.unsafe_value_warning;
        NumberEditor.show(this, label, current, message,
                value -> safetyCheck && (catLevel ? value > maximum : unsafeEditorValue(label, value)),
                getString(warning, minimum, maximum), value -> {
                    change.apply(value);
                    workingCopy = document.toBytes();
                    persistSession(false, label);
                    pages.refresh();
                }, this::showFieldError);
    }
    private boolean unsafeEditorValue(String label, int value) {
        String s = label.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("platinum") || s.contains("白金")) return value > 9;
        if (s.contains("legend ticket") || s.contains("传说票") || s.contains("黑金")) return value > 1;
        if (s.contains("cat food") || s.contains("猫罐头")) return value > 45000;
        if (s.contains("base level") || s.contains("基础等级")) return value > 20;
        if (s.contains("plus level") || s.contains("加值等级")) return value > 10;
        return false;
    }
    private int unsafeMinimum(String label) {
        String s=label.toLowerCase(java.util.Locale.ROOT);
        return s.contains("base level")||s.contains("基础等级")?1:0;
    }
    private int unsafeMaximum(String label) {
        String s = label.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("platinum") || s.contains("白金")) return 9;
        if (s.contains("legend ticket") || s.contains("传说票") || s.contains("黑金")) return 1;
        if (s.contains("cat food") || s.contains("猫罐头")) return 45000;
        if (s.contains("base level") || s.contains("基础等级")) return 20;
        if (s.contains("plus level") || s.contains("加值等级")) return 10;
        return 30;
    }
    private void showFieldError() { showFieldError(new IllegalStateException("Save field parsing failed")); }
    private void showFieldError(Throwable error) {
        reportError(activeFeatureId < 0 ? "editor-field" : "editor-field-" + activeFeatureId, error);
        Toast.makeText(this,R.string.field_parse_failed,Toast.LENGTH_LONG).show();
    }

    private void captureError(String operation, Throwable error) {
        captureError(operation, error, document == null ? workingCopy : document.toBytes());
    }

    private void captureError(String operation, Throwable error, byte[] save) {
        DebugReporter.record(operation, error, save);
    }

    private void reportError(String operation, Throwable error) {
        reportError(operation, error, document == null ? workingCopy : document.toBytes());
    }

    private void reportError(String operation, Throwable error, byte[] save) {
        captureError(operation, error, save);
        if (!activityActive()) return;
        runOnUiThread(this::offerErrorReport);
    }

    private void offerErrorReport() {
        if (!activityActive() || errorReportShowing) return;
        errorReportShowing = true;
        AlertDialog dialog = new AppDialog(this)
                .setTitle(R.string.debug_error_title)
                .setMessage(R.string.debug_error_message)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.debug_copy_log, (d, which) -> copyDebugReport())
                .create();
        dialog.setOnDismissListener(ignored -> errorReportShowing = false);
        dialog.show();
    }

    private void copyDebugReport() {
        Executors.newSingleThreadExecutor().execute(() -> {
            String report = DebugReporter.report();
            runOnUiThread(() -> {
                android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.debug_copy_log), report));
                Toast.makeText(this, R.string.debug_log_copied, Toast.LENGTH_LONG).show();
            });
        });
    }
    private void editString(String label,String current,StringChange change) { EditText field=new EditText(this);field.setSingleLine(true);field.setText(current);new AppDialog(this).setTitle(label).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{change.apply(field.getText().toString());workingCopy=document.toBytes();persistSession(false,label);}catch(Exception e){Toast.makeText(this,R.string.invalid_credential_length,Toast.LENGTH_LONG).show();}}).show(); }

    private void showHistory() {
        if(sessionId==null){Toast.makeText(this,R.string.history_restore_failed,Toast.LENGTH_SHORT).show();return;}
        try {
            SessionStore.History history=sessionStore.history(sessionId);String[] rows=new String[history.entries.size()];DateFormat format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
            for(int i=0;i<rows.length;i++){SessionStore.HistoryEntry entry=history.entries.get(i);String label=entry.initial?getString(R.string.history_initial):historyDisplayLabel(entry.label);String current=i==history.currentIndex?getString(R.string.history_current):"";rows[i]=getString(R.string.option_number,i+1)+getString(R.string.history_row,format.format(new Date(entry.modifiedAt)),label,current);}
            LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(20),dp(4),dp(20),0);TextView note=new TextView(this);note.setText(R.string.history_limit_note);note.setTextColor(getColor(R.color.muted));note.setPadding(0,0,0,dp(8));layout.addView(note);
            LinearLayout navigation=new LinearLayout(this);navigation.setOrientation(LinearLayout.HORIZONTAL);MaterialButton undo=new MaterialButton(this);undo.setText(R.string.history_undo);MaterialButton redo=new MaterialButton(this);redo.setText(R.string.history_redo);navigation.addView(undo,new LinearLayout.LayoutParams(0,dp(48),1));navigation.addView(redo,new LinearLayout.LayoutParams(0,dp(48),1));layout.addView(navigation);
            ListView list=new ListView(this);list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,rows));layout.addView(list,new LinearLayout.LayoutParams(-1,dp(320)));
            AlertDialog dialog=new AppDialog(this).setTitle(R.string.history_title).setView(layout).setNegativeButton(R.string.close,null).create();
            undo.setEnabled(history.currentIndex>0);redo.setEnabled(history.currentIndex<history.entries.size()-1);undo.setOnClickListener(v->restoreHistoryState(history.currentIndex-1,dialog));redo.setOnClickListener(v->restoreHistoryState(history.currentIndex+1,dialog));list.setOnItemClickListener((parent,row,position,id)->{if(position!=history.currentIndex)restoreHistoryState(position,dialog);});dialog.show();
        } catch(Exception error){reportError("history-list",error);Toast.makeText(this,R.string.history_restore_failed,Toast.LENGTH_LONG).show();}
    }
    private void restoreHistoryState(int index,AlertDialog dialog) {
        try {SessionStore.Session restored=sessionStore.restoreHistory(sessionId,index);document=SaveDocument.open(restored.save);workingCopy=restored.save;openedName=restored.name;accountPassword=restored.password;dialog.dismiss();showEditor();refreshSessionList();Toast.makeText(this,R.string.history_restored,Toast.LENGTH_SHORT).show();}
        catch(Exception error){reportError("history-restore",error);Toast.makeText(this,R.string.history_restore_failed,Toast.LENGTH_LONG).show();}
    }
    private String historyDisplayLabel(String label) {
        if("repair_native_tail".equals(label))return getString(R.string.incomplete_tail_repair);
        if("clear_rank_notifications".equals(label))return getString(R.string.clear_rank_notifications);
        if(label!=null&&label.startsWith("feature:")){try{int id=Integer.parseInt(label.substring(8));String[] features=getResources().getStringArray(R.array.feature_names);if(id>=0&&id<features.length)return features[id];}catch(NumberFormatException ignored){}}
        if("batch".equals(label))return getString(R.string.history_batch_edit);if("edit".equals(label))return getString(R.string.history_generic_edit);return label==null||label.isEmpty()?getString(R.string.history_generic_edit):label;
    }
    private String stableHistoryLabel(String requested) { if("repair_native_tail".equals(requested)||"clear_rank_notifications".equals(requested))return requested;if(activeFeatureId>=0)return "feature:"+activeFeatureId;return "batch".equals(requested)?"batch":"edit"; }

    private void showAbout() {
        screenBeforeAbout = screen;
        screen = Screen.ABOUT;
        title.setText(R.string.about);
        View view = inflate(R.layout.screen_about);
        ((TextView) view.findViewById(R.id.version)).setText(getString(R.string.version_format, BuildConfig.VERSION_NAME));
        android.widget.CompoundButton classic = view.findViewById(R.id.classicUi);
        classic.setChecked(EditorPages.classic(this));
        classic.setOnCheckedChangeListener((button,checked) ->
                getSharedPreferences("interface",MODE_PRIVATE).edit().putBoolean("classic",checked).apply());
        view.findViewById(R.id.sponsorsButton).setOnClickListener(v -> SponsorsDialog.show(this,networkExecutor));
        view.findViewById(R.id.officialWebsite).setOnClickListener(v -> openUrl("https://bcsfe.cutefireflyuwu.sbs"));
        view.findViewById(R.id.qqGroup).setOnClickListener(v -> copyToClipboard("QQ", "760083692"));
        view.findViewById(R.id.discordServer).setOnClickListener(v -> copyToClipboard("Discord", "EE5HceeqYsS"));
        view.findViewById(R.id.androidRepo).setOnClickListener(v -> openUrl("https://github.com/tuxKOH/BCSFE-Android"));
        view.findViewById(R.id.pythonRepo).setOnClickListener(v -> openUrl("https://github.com/fieryhenry/BCSFE-Python"));
        view.findViewById(R.id.languageButton).setOnClickListener(v -> new AppDialog(this).setTitle(R.string.choose_language)
                .setItems(R.array.language_options,(d,index)->AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(index==0?"en":"zh-CN"))).show());
    }

    private void openUrl(String url) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
    private void copyToClipboard(String label, String value) {
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, value));
            Toast.makeText(this, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show();
        }
    }
    private void toggleSessions(){if(sessionPanel.getVisibility()==View.VISIBLE)hideSessions();else showSessions();}
    private void showSessions(){
        refreshSessionList();
        sessionPanel.animate().cancel(); sessionScrim.animate().cancel();
        sessionScrim.setVisibility(View.VISIBLE); sessionScrim.setAlpha(0f); sessionScrim.animate().alpha(1f).setDuration(180).start();
        sessionPanel.setVisibility(View.VISIBLE); sessionPanel.setAlpha(0f); sessionPanel.setTranslationX(-dp(48));
        sessionPanel.animate().alpha(1f).translationX(0f).setDuration(220).start();
    }
    private void hideSessions(){
        sessionPanel.animate().cancel(); sessionScrim.animate().cancel();
        sessionPanel.animate().alpha(0f).translationX(-dp(48)).setDuration(180).withEndAction(()->{
            sessionPanel.setVisibility(View.GONE); sessionPanel.setAlpha(1f); sessionPanel.setTranslationX(0f);
        }).start();
        sessionScrim.animate().alpha(0f).setDuration(160).withEndAction(()->{sessionScrim.setVisibility(View.GONE);sessionScrim.setAlpha(1f);}).start();
    }
    private void startNewSession(){if(!persistSession(true))return;sessionId=null;document=null;workingCopy=null;openedName=null;accountPassword=null;hideSessions();showHome();}
    private final class SessionRowAdapter extends BaseAdapter {
        private final List<SessionStore.Session> sessions;
        SessionRowAdapter(List<SessionStore.Session> sessions) { this.sessions = sessions; }
        @Override public int getCount() { return sessions.size(); }
        @Override public Object getItem(int position) { return sessions.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled == null ? LayoutInflater.from(MainActivity.this).inflate(R.layout.row_session, parent, false) : recycled;
            if (row.getTag() == null) {
                row.setTag(Boolean.TRUE); row.setAlpha(0f); row.setTranslationX(-dp(8));
                row.animate().alpha(1f).translationX(0f).setStartDelay(Math.min(position * 28L, 180L)).setDuration(220).start();
            }
            SessionStore.Session session = sessions.get(position);
            ((TextView) row.findViewById(R.id.sessionName)).setText(session.name);
            TextView badge = row.findViewById(R.id.sessionBadge);
            boolean current = session.id.equals(sessionId);
            badge.setText(current ? getString(R.string.session_current_badge) : "");
            badge.setVisibility(current ? View.VISIBLE : View.GONE);
            String modified = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(session.modifiedAt));
            ((TextView) row.findViewById(R.id.sessionMeta)).setText(getString(R.string.session_meta, modified, session.save.length));
            return row;
        }
    }

    private void configureSessionList(){
        sessionList.setOnItemClickListener((parent,row,position,id)->{try{List<SessionStore.Session> sessions=sessionStore.list();if(position>=sessions.size())return;openSession(sessions.get(position));hideSessions();}catch(Exception error){Toast.makeText(this,R.string.session_switch_failed,Toast.LENGTH_LONG).show();}});
        sessionList.setOnItemLongClickListener((parent,row,position,id)->{try{List<SessionStore.Session> sessions=sessionStore.list();if(position<sessions.size())showSessionActions(sessions.get(position));}catch(Exception error){Toast.makeText(this,R.string.session_switch_failed,Toast.LENGTH_LONG).show();}return true;});
        refreshSessionList();
    }
    private void refreshSessionList(){try{sessionList.setAdapter(new SessionRowAdapter(sessionStore.list()));}catch(Exception ignored){sessionList.setAdapter(new SessionRowAdapter(new ArrayList<>()));}}
    private void openSession(SessionStore.Session session)throws Exception{if(document!=null&&!persistSession(true))return;SaveDocument replacement=SaveDocument.open(session.save);sessionStore.setCurrent(session.id);sessionId=session.id;document=replacement;workingCopy=session.save;synchronized(apiDocumentLock){apiInitialCopy=workingCopy.clone();}openedName=session.name;accountPassword=session.password;showEditor();refreshSessionList();}
    private void showSessionActions(SessionStore.Session session){String[] actions={getString(R.string.rename_session),getString(R.string.delete_session)};new AppDialog(this).setTitle(session.name).setItems(actions,(d,i)->{if(i==0)renameSession(session);else deleteSession(session);}).setNegativeButton(R.string.close,null).show();}
    private void renameSession(SessionStore.Session session){EditText field=new EditText(this);field.setSingleLine(true);field.setText(session.name);new AppDialog(this).setTitle(R.string.rename_session).setView(dialogInput(field)).setNegativeButton(R.string.close,null).setPositiveButton(android.R.string.ok,(d,w)->{try{sessionStore.rename(session.id,field.getText().toString());SessionStore.Session renamed=sessionStore.load(session.id);if(session.id.equals(sessionId)&&renamed!=null){openedName=renamed.name;title.setText(openedName);}refreshSessionList();}catch(Exception error){Toast.makeText(this,R.string.session_save_failed,Toast.LENGTH_LONG).show();}}).show();}
    private void deleteSession(SessionStore.Session session){new AppDialog(this).setTitle(R.string.delete_session).setMessage(R.string.delete_session_confirm).setNegativeButton(R.string.close,null).setPositiveButton(R.string.delete_session,(d,w)->{try{boolean current=session.id.equals(sessionId);sessionStore.delete(session.id);if(current){sessionId=null;document=null;workingCopy=null;openedName=null;accountPassword=null;SessionStore.Session next=sessionStore.load();if(next==null)showHome();else openSession(next);}refreshSessionList();}catch(Exception error){Toast.makeText(this,R.string.session_discard_failed,Toast.LENGTH_LONG).show();}}).show();}
    private boolean persistSession() { return persistSession(false,null); }
    private boolean persistSession(boolean reportFailure) { return persistSession(reportFailure,null); }
    private boolean persistSession(boolean reportFailure,String historyLabel) {
        if(document==null)return true;
        try {
            workingCopy=document.toBytes();
            if(sessionId==null){SessionStore.Session session=sessionStore.create(workingCopy,openedName,accountPassword);sessionId=session.id;}
            else sessionStore.save(sessionId,workingCopy,openedName,accountPassword,stableHistoryLabel(historyLabel));
            refreshSessionList();
        } catch(Exception error) {
            if(reportFailure){reportError("session-save",error,workingCopy);Toast.makeText(this,R.string.session_save_failed,Toast.LENGTH_LONG).show();}
            return false;
        }
        checkRankIncreaseAfterEdit();
        return true;
    }
    private boolean restoreSession() { try { SessionStore.Session session=sessionStore.load();if(session==null)return false;sessionId=session.id;workingCopy=session.save;document=SaveDocument.open(workingCopy);synchronized(apiDocumentLock){apiInitialCopy=workingCopy.clone();}openedName=session.name;accountPassword=session.password;showEditor();refreshSessionList();Toast.makeText(this,R.string.session_restored,Toast.LENGTH_SHORT).show();return true;}catch(Exception e){reportError("session-restore",e,workingCopy);return false;} }
    private void confirmExit() { new AppDialog(this).setTitle(R.string.exit_confirm_title).setMessage(R.string.exit_confirm_message).setNegativeButton(R.string.close,null).setPositiveButton(R.string.exit_keep,(d,w)->{if(persistSession(true))finishAndRemoveTask();}).setNeutralButton(R.string.discard_session,(d,w)->confirmDiscard()).show(); }
    private void confirmDiscard() { new AppDialog(this).setTitle(R.string.discard_session).setMessage(R.string.discard_confirm).setNegativeButton(R.string.close,null).setPositiveButton(R.string.discard_session,(d,w)->{try{if(sessionId!=null)sessionStore.delete(sessionId);sessionId=null;document=null;workingCopy=null;openedName=null;accountPassword=null;SessionStore.Session next=sessionStore.load();if(next==null)showHome();else openSession(next);refreshSessionList();}catch(Exception error){Toast.makeText(this,R.string.session_discard_failed,Toast.LENGTH_LONG).show();}}).show(); }
    private View inflate(int layout) { classicCategoryBack=null; pages.clear(); content.removeAllViews(); View v = LayoutInflater.from(this).inflate(layout, content, false);v.setAlpha(0f);v.setTranslationY(dp(12));content.addView(v);v.animate().alpha(1f).translationY(0f).setDuration(200).start();return v; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    /** Gives every single-field dialog the same readable horizontal rhythm. */
    private FrameLayout dialogInput(EditText field) {
        FrameLayout container = new FrameLayout(this);
        container.setPadding(dp(24), dp(8), dp(24), dp(4));
        field.setMinHeight(dp(52));
        field.setPadding(dp(12), dp(4), dp(12), dp(4));
        container.addView(field, new FrameLayout.LayoutParams(-1, -2));
        return container;
    }
    private String displayName(Uri uri) {
        try (var cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {String name=cursor.getString(0);if(name!=null&&!name.trim().isEmpty())return name;}
        }
        return "SAVE_DATA";
    }
    private static String hex(byte[] bytes) { StringBuilder out = new StringBuilder(); for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b)); return out.toString(); }

    @Override public void onBackPressed() {
        if (sessionPanel.getVisibility() == View.VISIBLE) hideSessions();
        else if (pages.back()) return;
        else if (classicCategoryBack!=null) classicCategoryBack.run();
        else if (screen == Screen.EDITOR) confirmExit();
        else if (screen == Screen.ABOUT && screenBeforeAbout == Screen.EDITOR && document != null) {
            try { showEditor(); } catch (Exception error) { showHome(); }
        }
        else if (screen != Screen.HOME) showHome();
        else super.onBackPressed();
    }
    @Override protected void onPause() { persistSession(); super.onPause(); }

    /** Handles the optional loopback API used for deterministic editor testing and automation. */
    private LocalApiServer.Response handleLocalApi(String method, String target,
                                                   java.util.Map<String, String> headers, byte[] body) {
        try {
            String path = target;
            int queryAt = path.indexOf('?');
            String query = queryAt < 0 ? "" : path.substring(queryAt + 1);
            if (queryAt >= 0) path = path.substring(0, queryAt);
            if ("OPTIONS".equalsIgnoreCase(method)) return LocalApiServer.Response.text(204, "{}");
            if ("GET".equalsIgnoreCase(method) && "/status".equals(path)) return apiStatus();
            if ("GET".equalsIgnoreCase(method) && "/export".equals(path)) return apiExport();
            if ("POST".equalsIgnoreCase(method) && "/import".equals(path)) return apiImport(body, query);
            if ("POST".equalsIgnoreCase(method) && "/edit".equals(path)) return apiEdit(body);
            if ("POST".equalsIgnoreCase(method) && "/reset".equals(path)) return apiReset();
            return LocalApiServer.Response.text(404, "{\"error\":\"unknown endpoint\"}");
        } catch (Exception error) {
            JSONObject result = new JSONObject();
            try { result.put("error", error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()); }
            catch (Exception ignored) { }
            return LocalApiServer.Response.text(400, result.toString());
        }
    }

    private LocalApiServer.Response apiStatus() {
        synchronized (apiDocumentLock) {
            JSONObject result = new JSONObject();
            try {
                result.put("loopbackOnly", true);
                result.put("port", LocalApiServer.DEFAULT_PORT);
                result.put("loaded", document != null);
                if (document != null) {
                    byte[] data = document.toBytes();
                    result.put("region", document.region().code());
                    result.put("gameVersion", document.gameVersion());
                    result.put("length", data.length);
                    result.put("sha256", hex(MessageDigest.getInstance("SHA-256").digest(data)));
                    result.put("checksumValid", !document.needsUnsupportedImportWarning() || document.isOfficiallySupportedVersion());
                }
            } catch (Exception error) {
                try { result.put("error", error.getMessage()); } catch (Exception ignored) { }
            }
            return LocalApiServer.Response.text(200, result.toString());
        }
    }

    private LocalApiServer.Response apiExport() {
        synchronized (apiDocumentLock) {
            if (document == null) return LocalApiServer.Response.text(404, "{\"error\":\"no save loaded\"}");
            return LocalApiServer.Response.download(200, "EDITED_SAVE_DATA.save", document.toBytes());
        }
    }

    private LocalApiServer.Response apiImport(byte[] source, String query) throws Exception {
        if (source == null || source.length == 0) throw new IllegalArgumentException("empty save");
        SaveDocument.Region hint = null;
        for (String part : query.split("&")) {
            if (part.startsWith("region=")) hint = SaveDocument.Region.fromCode(part.substring(7));
        }
        SaveDocument replacement;
        try { replacement = SaveDocument.open(source); }
        catch (IllegalArgumentException unsupported) { replacement = SaveDocument.openForInspection(source, hint); }
        synchronized (apiDocumentLock) {
            document = replacement;
            workingCopy = replacement.toBytes();
            apiInitialCopy = workingCopy.clone();
            openedName = "API_IMPORT.save";
            accountPassword = null;
            persistApiSession();
        }
        // The loopback API is also used for high-volume differential tests.
        // Do not enqueue a full editor re-inflation for every import: doing so
        // floods the main thread and retains a large number of transient view
        // hierarchies while callers are only interested in the byte buffer.
        // The normal UI import path still calls showEditor() directly.
        return apiStatus();
    }

    private LocalApiServer.Response apiReset() throws Exception {
        synchronized (apiDocumentLock) {
            if (apiInitialCopy == null) return LocalApiServer.Response.text(404, "{\"error\":\"no reset snapshot\"}");
            try { document = SaveDocument.open(apiInitialCopy); }
            catch (IllegalArgumentException unsupported) {
                document = SaveDocument.openForInspection(apiInitialCopy, document == null ? null : document.region());
            }
            workingCopy = document.toBytes();
            persistApiSession();
        }
        return apiStatus();
    }

    private LocalApiServer.Response apiEdit(byte[] body) throws Exception {
        JSONObject request = new JSONObject(new String(body, java.nio.charset.StandardCharsets.UTF_8));
        String operation = request.optString("op", request.optString("method", ""));
        if (operation.isEmpty()) throw new IllegalArgumentException("missing op");
        synchronized (apiDocumentLock) {
            if (document == null) throw new IllegalStateException("no save loaded");
            Object result = invokeApiOperation(operation, request);
            workingCopy = document.toBytes();
            persistApiSession();
            JSONObject response = new JSONObject();
            response.put("ok", true);
            response.put("op", operation);
            response.put("length", workingCopy.length);
            response.put("sha256", hex(MessageDigest.getInstance("SHA-256").digest(workingCopy)));
            if (result != null) response.put("result", result);
            return LocalApiServer.Response.text(200, response.toString());
        }
    }

    private void persistApiSession() throws Exception {
        if (sessionId == null) {
            SessionStore.Session session = sessionStore.create(workingCopy, openedName, accountPassword);
            sessionId = session.id;
        } else {
            // API differential runs can apply hundreds of edits in one
            // process.  Do not append a half-megabyte history snapshot for
            // every machine-generated request; interactive UI saves still
            // use persistSession(...) and retain their normal history.
            sessionStore.save(sessionId, workingCopy, openedName, accountPassword);
        }
    }

    private Object invokeApiOperation(String name, JSONObject request) throws Exception {
        if (!name.matches("(?i)(set|clear|unlock|add|remove|reset|grant|convert|fix|max|force|enable|trade|buy)[A-Za-z0-9_]*"))
            throw new IllegalArgumentException("operation is not editable");
        JSONArray supplied = request.optJSONArray("args");
        Method[] methods = SaveDocument.class.getMethods();
        for (Method method : methods) {
            if (!method.getName().equals(name) || !Modifier.isPublic(method.getModifiers())) continue;
            Class<?>[] types = method.getParameterTypes();
            JSONArray args = supplied;
            if (args == null) {
                args = new JSONArray();
                if (types.length == 1) args.put(request.has("value") ? request.get("value") : request.opt("enabled"));
                else if (types.length != 0) continue;
            }
            if (args.length() != types.length) continue;
            Object[] converted = new Object[types.length];
            try {
                for (int i = 0; i < types.length; i++) converted[i] = convertApiArgument(args.get(i), types[i]);
                return method.invoke(document, converted);
            } catch (IllegalArgumentException ignored) { }
            catch (InvocationTargetException target) {
                Throwable cause = target.getCause();
                if (cause instanceof Exception) throw (Exception) cause;
                throw target;
            }
        }
        throw new IllegalArgumentException("unknown operation or arguments: " + name);
    }

    private static Object convertApiArgument(Object value, Class<?> type) {
        if (type.isArray()) {
            if (!(value instanceof JSONArray)) throw new IllegalArgumentException("array argument required");
            JSONArray array = (JSONArray) value;
            Class<?> component = type.getComponentType();
            Object converted = java.lang.reflect.Array.newInstance(component, array.length());
            for (int i = 0; i < array.length(); i++) {
                java.lang.reflect.Array.set(converted, i, convertApiArgument(array.opt(i), component));
            }
            return converted;
        }
        if (type == int.class || type == Integer.class) return ((Number) value).intValue();
        if (type == long.class || type == Long.class) return ((Number) value).longValue();
        if (type == double.class || type == Double.class) return ((Number) value).doubleValue();
        if (type == boolean.class || type == Boolean.class) return (Boolean) value;
        if (type == String.class) return String.valueOf(value);
        if (type.isEnum()) return Enum.valueOf((Class) type, String.valueOf(value).toUpperCase(Locale.ROOT));
        throw new IllegalArgumentException("unsupported argument type");
    }
}
