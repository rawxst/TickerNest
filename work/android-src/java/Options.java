package app.stocktracker.india;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.text.InputFilter;
import android.util.Patterns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static app.stocktracker.india.Ui.*;
import static app.stocktracker.india.Words.tr;

final class Options {
    private static final int EXPORT=640, IMPORT=641;
    private static final String RELEASE="TickerNest 5.1";
    private final Activity a;
    private final StockBook book;
    private final MarketEngine engine;
    private final SharedPreferences prefs;
    private final boolean fixedServer;
    private final String publisher, support;
    private final Runnable dataSheet, listChanged, appearance, clearCharts, customize;
    private final String[] modes={"System","Light","Dark"};
    private final String[] languages={"English","हिन्दी","मराठी"};
    private final String[] homes={"Markets","Watchlist","Alerts","Explore"};
    private final String[] tips={"Watch your favourites","Explore price history","Stay up to date"};
    private final String[] help={
        "Tap a heart to save a stock in the current watchlist. Switch lists or create another from the list name.",
        "Open a stock to inspect prices, switch to candles or compare two companies across the same dates.",
        "Pin your watchlist to the home screen or set an alert. Prices may be delayed. Check the time beside each quote."
    };

    Options(Activity a,StockBook book,MarketEngine engine,Runnable dataSheet,Runnable listChanged,Runnable appearance,
            Runnable clearCharts,Runnable customize) {
        this.customize=customize;
        this.clearCharts=clearCharts;
        this.a=a; this.book=book; this.engine=engine; this.dataSheet=dataSheet;
        this.listChanged=listChanged; this.appearance=appearance;
        prefs=Theme.preferences(a);
        fixedServer=!a.getString(R.string.market_server).isEmpty();
        publisher=a.getString(R.string.publisher_name).trim();
        String email=a.getString(R.string.support_email).trim();
        support=Patterns.EMAIL_ADDRESS.matcher(email).matches() ? email : "";
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(a,Theme.dark(a) ? android.R.style.Theme_Material_Dialog_Alert :
                android.R.style.Theme_Material_Light_Dialog_Alert);
    }
    private void toast(String text) { Toast.makeText(a,text,Toast.LENGTH_SHORT).show(); }
    private void message(String title,String text) {
        dialog().setTitle(tr(title)).setMessage(text).setPositiveButton(android.R.string.ok,null).show();
    }

    void welcome() {
        if(a.isFinishing() || a.isDestroyed() || prefs.getBoolean("intro4",false)) return;
        prefs.edit().putBoolean("intro4",true).apply();
        tutorial(0);
    }

    private void tutorial(int step) {
        LinearLayout page=stack(a);
        inset(page,22,10);
        LinearLayout head=row(a);
        String[] icons={"heart_on","market_on","widget"};
        ImageView icon=icon(a,icons[step],ACCENT,26);
        icon.setBackground(bg(a,LIGHT,16));
        inset(icon,12,12);
        add(head,icon,52,52);
        gap(head,12);
        add(head,text(a,"TickerNest   /   "+(step+1)+" of 3",14,MUTED,650),0,AUTO);
        add(page,head,FILL,AUTO);
        gap(page,18);
        add(page,text(a,tips[step],22,INK,720),FILL,AUTO);
        gap(page,8);
        add(page,text(a,help[step],15,MUTED,450),FILL,AUTO);
        AlertDialog.Builder intro=dialog().setView(scroll(page)).setPositiveButton(tr(step==2 ? "Done" : "Next"),
                (d,k) -> { if(step<2) tutorial(step+1); });
        if(step<2) intro.setNegativeButton(tr("Skip"),null);
        intro.show();
    }

    private LinearLayout group(LinearLayout panel,String name) {
        gap(panel,panel.getChildCount()==0 ? 4 : 24);
        TextView heading=text(a,name,18,INK,700);
        if(Build.VERSION.SDK_INT>=28) heading.setAccessibilityHeading(true);
        add(panel,heading,FILL,AUTO);
        gap(panel,12);
        LinearLayout section=stack(a);
        section.setBackground(bg(a,PAPER,20));
        section.setClipToOutline(true);
        add(panel,section,FILL,AUTO);
        return section;
    }

    private void item(LinearLayout panel,String symbol,String label,String secondary,Runnable click) {
        LinearLayout line=row(a);
        if(panel.getChildCount()>0) {
            View rule=new View(a);
            rule.setBackgroundColor(LINE);
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(FILL,1);
            size.setMargins(dp(a,54),0,dp(a,16),0);
            panel.addView(rule,size);
        }
        inset(line,16,12);
        line.setMinimumHeight(dp(a,56));
        ImageView icon=icon(a,symbol,"trash".equals(symbol) ? DOWN : INK,22);
        add(line,icon,22,22);
        gap(line,16);
        LinearLayout title=stack(a);
        add(title,text(a,label,16,INK,620),FILL,AUTO);
        if(secondary!=null) {
            gap(title,2);
            add(title,single(text(a,secondary,13,MUTED,480)),FILL,AUTO);
        }
        add(line,title,0,AUTO);
        add(line,icon(a,"chevron",MUTED,18),18,18);
        tap(line,0,12,click);
        add(panel,line,FILL,AUTO);
    }

    void render(LinearLayout panel) {
        inset(panel,20,0);
        LinearLayout section=group(panel,"Display");
        item(section,"sliders","Customize Markets","Index, stocks and mini charts",customize);
        item(section,"night","Appearance",modes[prefs.getInt("theme",0)],
                () -> pick("theme","Appearance",modes));
        item(section,"language","Language",languages[Words.language],
                () -> pick("language","Language",languages));
        item(section,"layers","Start screen",homes[prefs.getInt("home",0)],
                () -> pick("home","Start screen",homes));
        item(section,"widget","Home screen widget",book.active,this::pinWidget);
        section=group(panel,"Watchlists");
        item(section,"cloud","Back up watchlists","Save to a file or cloud drive",() -> chooseFile(true));
        item(section,"restore","Restore watchlists","Merge a saved file",() -> chooseFile(false));
        section=group(panel,"Data and privacy");
        item(section,"sliders","Market data",fixedServer ? backgroundProvider() : engine.hosted() ?
                "Hosted service" : engine.subscribed() ? "Global Datafeeds" : "NSE India",dataSheet);
        if(!fixedServer) item(section,"wifi","Quote server",engine.hosted() ? backgroundProvider() :
                "Optional HTTPS connection",this::serverDialog);
        item(section,"trash","Clear saved charts","Up to 16 charts for 7 days",()->dialog()
                .setTitle(tr("Clear saved charts"))
                .setMessage(tr("Remove offline charts from this phone? Your watchlists and alerts will stay."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Clear"),(d,i)->{ clearCharts.run(); toast(tr("Saved charts cleared.")); }).show());
        item(section,"privacy","Privacy",null,this::privacy);
        String policy=a.getString(R.string.privacy_url);
        if(Server.valid(policy)) item(section,"book","Full privacy policy",Uri.parse(policy).getHost(),()->{
            try { a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(policy))); }
            catch(ActivityNotFoundException | SecurityException missing) { toast(tr("No browser available.")); }
        });
        item(section,"trash","Erase app data","Reset TickerNest on this device",this::confirmReset);
        section=group(panel,"Help");
        item(section,"book","Tutorial",null,() -> tutorial(0));
        item(section,"chat","Send feedback",support.isEmpty() ? "Choose where to share a report" : support,this::feedback);
        item(section,"book","Licences","DM Sans · Phosphor Icons",this::licences);
        item(section,"info","About",RELEASE,this::about);
        gap(panel,20);
    }

    private void pick(String key,String title,String[] labels) {
        String[] choices=labels.clone();
        for(int i=0; i<choices.length; i++) choices[i]=tr(choices[i]);
        dialog().setTitle(tr(title)).setSingleChoiceItems(choices,prefs.getInt(key,0),(d,i)->{
            d.dismiss();
            prefs.edit().putInt(key,i).apply();
            appearance.run();
        }).setNegativeButton(android.R.string.cancel,null).show();
    }

    void toggleMode() {
        prefs.edit().putInt("theme",Theme.dark(a) ? 1 : 2).apply();
        appearance.run();
    }

    private EditText input(int max,String initial,String hint) {
        EditText box=new EditText(a);
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        box.setSingleLine(true);
        box.setTextColor(INK);
        box.setHintTextColor(MUTED);
        box.setHint(hint);
        box.setText(initial);
        box.setSelection(initial.length());
        box.setTypeface(a.getResources().getFont(R.font.dm_sans));
        box.setBackground(bg(a,PAPER,12));
        inset(box,13,14);
        return box;
    }

    private LinearLayout field(View box) {
        LinearLayout wrapper=stack(a);
        inset(wrapper,21,12);
        add(wrapper,box,FILL,AUTO);
        return wrapper;
    }

    void serverDialog() {
        if(fixedServer) {
            message("Market data",backgroundProvider()+"\n"+
                book.snapshot.optString("delayLabel",tr("Prices may be delayed."))+"\n"+
                tr(StockBook.when(book.snapshot.optLong("asOf"))));
            return;
        }
        if(!engine.hosted() && engine.subscribed()) {
            message("Quote server",tr("Disconnect the current session from Market data first."));
            return;
        }
        EditText endpoint=input(300,Server.base(a),"https://");
        endpoint.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog.Builder builder=dialog().setTitle(tr("Quote server"))
                .setMessage(tr("Use only a trusted TickerNest server. It receives requested symbols and supplies prices, news and events. Never enter a key here."))
                .setView(field(endpoint)).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Connect"),null);
        if(engine.hosted()) builder.setNeutralButton(tr("Disconnect"),(d,i)->connect(""));
        AlertDialog sheet=builder.show();
        sheet.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String url=endpoint.getText().toString().trim().replaceAll("/+$","");
            if(!Server.valid(url)) { endpoint.setError(tr("Enter an HTTPS address")); return; }
            sheet.dismiss();
            connect(url);
        });
    }

    private void connect(String url) {
        prefs.edit().putString("server",url).apply();
        engine.reconnect();
        appearance.run();
    }

    private String backgroundProvider() {
        return engine.hosted() ? Uri.parse(Server.base(a)).getHost() : "NSE India";
    }

    private void pinWidget() {
        String info=tr("The widget shows your list name and up to three stocks on the home screen. It requests prices from %s even when the app is closed. Remove the widget to stop its updates.");
        dialog().setTitle(tr("Home screen widget")).setMessage(String.format(Locale.ROOT,info,backgroundProvider()))
                .setNegativeButton(tr("Cancel"),null)
                .setPositiveButton(tr("Add"),(d,i)->MarketWidget.pin(a)).show();
    }

    View listHeader() {
        LinearLayout header=row(a);
        inset(header,0,6);
        LinearLayout picker=row(a);
        inset(picker,16,14);
        add(picker,icon(a,"layers",INK,21),21,21);
        gap(picker,12);
        add(picker,single(text(a,book.active,18,INK,680)),0,AUTO);
        TextView count=text(a,String.valueOf(book.saved.size()),13,MUTED,650);
        count.setTag("list-count");
        add(picker,count,AUTO,AUTO);
        gap(picker,9);
        add(picker,icon(a,"caret",MUTED,17),17,17);
        tap(picker,PAPER,16,this::chooseList);
        add(header,picker,0,AUTO);
        gap(header,10);
        ImageView manage=icon(a,"dots",INK,23);
        inset(manage,10,10);
        manage.setContentDescription(tr("Manage watchlists"));
        tap(manage,PAPER,16,()->manage(manage));
        add(header,manage,48,48);
        return header;
    }

    private void chooseList() {
        ArrayList<String> names=new ArrayList<>(book.lists.keySet());
        names.add("+   "+tr("New watchlist"));
        dialog().setTitle(tr("Select a watchlist")).setSingleChoiceItems(names.toArray(new String[0]),
                names.indexOf(book.active),(d,i)->{
            d.dismiss();
            if(i==names.size()-1) edit(false);
            else { book.select(names.get(i)); listChanged.run(); }
        }).show();
    }

    void swipe(int direction) {
        if(book.lists.size()<2) return;
        ArrayList<String> names=new ArrayList<>(book.lists.keySet());
        int next=Math.floorMod(names.indexOf(book.active)+direction,names.size());
        book.select(names.get(next));
        listChanged.run();
    }

    private void manage(View anchor) {
        String active=book.active;
        LinearLayout menu=stack(a);
        menu.setBackground(bg(a,PAPER,18));
        menu.setClipToOutline(true);
        inset(menu,6,6);
        int width=Math.min(dp(a,264),a.getResources().getDisplayMetrics().widthPixels-dp(a,32));
        PopupWindow popup=new PopupWindow(menu,width,AUTO,true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        popup.setElevation(dp(a,10));
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);
        String[] titles={"New watchlist","Rename","Home screen widget","Delete"};
        String[] icons={"plus","edit","widget","trash"};
        for(int i=0;i<(book.lists.size()>1 ? 4 : 3);i++) {
            int slot=i, tint=i==3 ? DOWN : INK;
            LinearLayout option=row(a);
            inset(option,12,12);
            option.setMinimumHeight(dp(a,48));
            add(option,icon(a,icons[i],tint,20),20,20);
            gap(option,12);
            add(option,text(a,titles[i],15,tint,600),0,AUTO);
            tap(option,0,12,()->{
                popup.dismiss();
                if(!active.equals(book.active)) return;
                if(slot<2) edit(slot==1);
                else if(slot==2) pinWidget();
                else HoldDelete.show(a,String.format(Locale.ROOT,tr("Delete %s?"),active),
                        tr("This removes the list and its saved stocks from this device."),()->{
                    if(active.equals(book.active)) { book.deleteActive(); listChanged.run(); }
                });
            });
            add(menu,option,FILL,AUTO);
        }
        if(android.animation.ValueAnimator.areAnimatorsEnabled()) {
            menu.setPivotX(width-anchor.getWidth()/2f);
            menu.setPivotY(0);
            menu.setScaleX(.25f);
            menu.setScaleY(.18f);
            menu.setAlpha(0);
            menu.setTranslationY(-anchor.getHeight()*.45f);
            for(int i=0;i<menu.getChildCount();i++) {
                View item=menu.getChildAt(i);
                item.setAlpha(0);
                item.animate().alpha(1).setStartDelay(55+i*25).setDuration(145).start();
            }
            menu.animate().scaleX(1).scaleY(1).alpha(1).translationY(0)
                    .setDuration(245).setInterpolator(EASE).start();
        }
        popup.showAsDropDown(anchor,0,dp(a,4),Gravity.END);
    }

    private void edit(boolean rename) {
        EditText name=input(34,rename ? book.active : "",tr("List name"));
        AlertDialog modal=dialog().setTitle(tr(rename ? "Rename" : "New watchlist"))
                .setView(field(name)).setPositiveButton(tr("Save"),null).setNegativeButton(android.R.string.cancel,null).show();
        modal.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(value.isEmpty() || (book.lists.containsKey(value) && !(rename && value.equals(book.active)))) {
                name.setError(tr("Enter a unique name")); return;
            }
            if(rename) book.rename(value); else book.select(value);
            modal.dismiss();
            listChanged.run();
        });
    }

    private void chooseFile(boolean write) {
        Intent picker=new Intent(write ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(write ? "application/json" : "*/*");
        if(write) picker.putExtra(Intent.EXTRA_TITLE,"TickerNest-watchlists.json");
        try { a.startActivityForResult(picker,write ? EXPORT : IMPORT); }
        catch(ActivityNotFoundException | SecurityException missing) { toast(tr("No file picker available.")); }
    }

    void document(int code,Uri uri) {
        if((code!=EXPORT && code!=IMPORT) || uri==null || !"content".equals(uri.getScheme())) return;
        String backup=code==EXPORT ? book.backup() : null;
        Server.pool.execute(()->{
            try {
                if(code==EXPORT) {
                    try(OutputStream stream=a.getContentResolver().openOutputStream(uri,"wt")) {
                        if(stream==null) throw new IOException();
                        stream.write(backup.getBytes(StandardCharsets.UTF_8));
                    }
                    a.runOnUiThread(()->toast(tr("Watchlists saved.")));
                } else {
                    String file=Server.read(a.getContentResolver().openInputStream(uri),300000);
                    a.runOnUiThread(()->{
                        if(a.isFinishing() || a.isDestroyed()) return;
                        dialog().setTitle(tr("Restore watchlists")).setMessage(tr("Merge this file into your watchlists? Existing symbols will be kept."))
                                .setNegativeButton(android.R.string.cancel,null)
                                .setPositiveButton(tr("Restore"),(d,i)->{
                                    try { int count=book.merge(file); listChanged.run(); toast(tr("Restored lists")+" · "+count); }
                                    catch(Exception bad) { toast(tr("Invalid watchlist file")); }
                                }).show();
                    });
                }
            } catch(Exception bad) { a.runOnUiThread(()->toast(tr("Could not access the selected file."))); }
        });
    }

    private ScrollView scroll(LinearLayout content) {
        ScrollView view=new ScrollView(a);
        view.addView(content,FILL,AUTO);
        return view;
    }

    private void paragraph(LinearLayout body,String value) {
        TextView line=text(a,value,15,INK,450);
        line.setLineSpacing(0,1.12f);
        add(body,line,FILL,AUTO);
        gap(body,6);
    }

    private void privacy() {
        LinearLayout body=stack(a);
        inset(body,22,10);
        paragraph(body,"TickerNest works without an account. It has no advertising or analytics SDK.");
        group(body,"On this device");
        paragraph(body,"Lists, alert rules and settings stay here until you change or erase them. Search remembers up to six symbols you open. Tap Clear in Search to remove them. Typed queries are never saved.");
        paragraph(body,"New quotes replace saved prices. The app can reuse the company directory for 24 hours and up to 16 multi-day charts for seven days. Clear saved charts in Settings.");
        group(body,"Market data");
        String provider=engine.subscribed() && !engine.hosted() ? "Global Datafeeds" : backgroundProvider();
        paragraph(body,String.format(Locale.ROOT,tr("%s receives your IP address, request times and the symbols and periods you request. List names and alert targets stay on your phone. Mini charts request a month of prices for visible stocks."),provider));
        if(!fixedServer) paragraph(body,"The app saves your chosen quote server address. A personal feed key goes to the address you enter and stays in memory for that session. NSE India supplies the directory when no server is set.");
        group(body,"Background checks");
        paragraph(body,String.format(Locale.ROOT,tr("Widgets and enabled background checks can request prices from %s while the app is closed. Remove widgets and turn off background checks in Alerts to stop these requests."),backgroundProvider()));
        paragraph(body,"Others can see widget prices on your home screen and may see alerts on your lock screen.");
        group(body,"Files and feedback");
        paragraph(body,"Backups contain list names and symbols in plain text. Your storage provider controls its copies. External links open websites with their own privacy policies.");
        paragraph(body,"Only the latest crash summary is kept locally. It contains the error type and code location when available. You decide whether to include it in feedback.");
        paragraph(body,"Erase app data in Settings resets this device’s copy. Exported files and feedback already shared stay with their recipients.");
        if(!publisher.isEmpty() || !support.isEmpty()) {
            group(body,"Contact");
            if(!publisher.isEmpty()) paragraph(body,publisher);
            if(!support.isEmpty()) {
                TextView email=text(a,support,15,INK,550);
                email.setTextIsSelectable(true);
                add(body,email,FILL,AUTO);
            }
        }
        AlertDialog.Builder sheet=dialog().setTitle(tr("Privacy")).setView(scroll(body))
                .setPositiveButton(tr("Done"),null);
        if(prefs.contains("last_crash")) sheet.setNeutralButton(tr("Clear crash report"),(d,i)->{
            prefs.edit().remove("last_crash").apply();
            toast(tr("Crash report cleared."));
        });
        sheet.show();
    }

    private void confirmReset() {
        AlertDialog sheet=dialog().setTitle(tr("Erase app data?"))
                .setMessage(tr("This permanently deletes watchlists, alerts, settings, saved prices, charts and diagnostics on this device. Android clears notifications, resets permissions and closes TickerNest.")+
                        "\n\n"+tr("Back up your lists first if needed. Exported files and feedback already shared are unaffected. This cannot be undone."))
                .setNegativeButton(tr("Cancel"),null)
                .setPositiveButton(tr("Erase"),(d,i)->{
                    ActivityManager manager=a.getSystemService(ActivityManager.class);
                    try {
                        if(manager!=null && manager.clearApplicationUserData()) return;
                    } catch(SecurityException restricted) { /* Android can restrict clearing storage. */ }
                    message("Erase app data",tr("Android could not start the reset. Check TickerNest storage in Android settings."));
                }).show();
        Button erase=sheet.getButton(AlertDialog.BUTTON_POSITIVE);
        erase.setTextColor(DOWN);
        erase.setFilterTouchesWhenObscured(true);
        sheet.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private void feedback() {
        AlertDialog.Builder builder=dialog().setTitle(tr("Send feedback"));
        LinearLayout body=stack(a);
        inset(body,22,12);
        String report=RELEASE+" · Android API "+Build.VERSION.SDK_INT;
        paragraph(body,report);
        if(!support.isEmpty()) paragraph(body,support);
        paragraph(body,"Leave out passwords, keys and private information. Review the recipient before sending.");
        EditText message=input(600,"",tr("Describe the problem"));
        message.setSingleLine(false);
        message.setMinLines(3);
        message.setMaxLines(6);
        message.setGravity(Gravity.TOP | Gravity.START);
        message.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        message.setSaveEnabled(false);
        add(body,message,FILL,AUTO);
        String crash=prefs.getString("last_crash","");
        CheckBox include=new CheckBox(builder.getContext());
        if(!crash.isEmpty()) {
            gap(body,10);
            include.setMinHeight(dp(a,48));
            include.setText(tr("Include crash report")+"\n"+crash);
            include.setTextColor(INK);
            include.setSaveEnabled(false);
            add(body,include,FILL,AUTO);
        }
        builder.setView(scroll(body)).setNegativeButton(tr("Cancel"),null)
                .setPositiveButton(tr("Share"),null);
        if(!support.isEmpty()) builder.setNeutralButton(tr("Email"),null);
        AlertDialog sheet=builder.show();
        View.OnClickListener compose=button->{
            String summary=report+(include.isChecked() ? "\n"+tr("Crash report")+" · "+crash : "");
            String content=summary+"\n"+message.getText().toString().trim();
            boolean email=button==sheet.getButton(AlertDialog.BUTTON_NEUTRAL);
            Intent send=email ? new Intent(Intent.ACTION_SENDTO,Uri.fromParts("mailto",support,null))
                    .putExtra(Intent.EXTRA_EMAIL,new String[]{support}) : new Intent(Intent.ACTION_SEND).setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT,"TickerNest · "+tr("Send feedback"));
            send.putExtra(Intent.EXTRA_TEXT,content);
            try {
                a.startActivity(email ? send : Intent.createChooser(send,tr("Share")));
                sheet.dismiss();
            } catch(ActivityNotFoundException | SecurityException unavailable) {
                toast(tr(email ? "No email app available. Try Share." : "No sharing app available."));
            }
        };
        sheet.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(compose);
        if(!support.isEmpty()) sheet.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(compose);
    }

    private void licences() {
        String[] names={"DM Sans · SIL Open Font License 1.1","Phosphor Icons · MIT"};
        dialog().setTitle(tr("Licences")).setItems(names,(d,i)->{
            try {
                int resource=i==0 ? R.raw.fontlicense : R.raw.iconlicense;
                String notice=Server.read(a.getResources().openRawResource(resource),50000);
                AlertDialog licence=dialog().setTitle(names[i]).setMessage(notice)
                        .setPositiveButton(tr("Done"),null).show();
                TextView text=licence.findViewById(android.R.id.message);
                if(text!=null) text.setTextIsSelectable(true);
            } catch(IOException unavailable) { toast(tr("Unable to open licences.")); }
        }).setNegativeButton(tr("Cancel"),null).show();
    }

    private void about() {
        String info=tr("Track Indian stocks and indices. Prices may be delayed. Check the source and time on each quote. TickerNest provides information only and offers no trading or investment advice.");
        if(!publisher.isEmpty()) info+="\n\n"+publisher;
        if(!support.isEmpty()) info+="\n"+support;
        dialog().setTitle(RELEASE).setMessage(info)
                .setPositiveButton(tr("Done"),null).setNeutralButton(tr("Licences"),(d,i)->licences()).show();
    }
}
