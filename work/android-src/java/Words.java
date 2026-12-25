package app.stocktracker.india;

import java.util.HashMap;
import java.util.Map;

/** UI strings only. Keep company names, exchange symbols and provider text unchanged. */
final class Words {
    static int language;
    private static final Map<String,String[]> LABELS = new HashMap<>();

    private static void word(String english, String hindi, String marathi) {
        LABELS.put(english, new String[]{hindi,marathi});
    }

    static String tr(String key) {
        if (key == null || language < 1 || language > 2) return key;
        String[] translations = LABELS.get(key);
        if (translations != null) return translations[language-1];
        if (key.startsWith("TickerNest   /   ") && key.endsWith(" of 3")) {
            return key.substring(0,key.length()-5) + "/3";
        }
        // Translate text around dynamic values, leaving prices and timestamps intact.
        if (key.contains("  ·  ")) {
            String[] parts = key.split("  ·  ", -1);
            for (int i=0; i<parts.length; i++) parts[i] = tr(parts[i]);
            return String.join("  ·  ",parts);
        }
        if (key.startsWith("At or above ")) return tr("At or above") + " " + key.substring(12);
        if (key.startsWith("At or below ")) return tr("At or below") + " " + key.substring(12);
        if (key.startsWith("Current quote  ")) return tr("Current quote") + "  " + key.substring(15);
        if (key.startsWith("Send alert symbols to ") && key.contains(" about every 15 minutes,")) {
            String provider = key.substring(22,key.indexOf(" about every 15 minutes,"));
            return language == 1
                    ? "ऐप बंद होने पर भी लगभग हर 15 मिनट में अलर्ट के शेयर कोड " + provider +
                        " को भेजें। Android की वजह से देरी हो सकती है और कुछ समय के लिए हुए बदलाव छूट सकते हैं।"
                    : "अ‍ॅप बंद असतानाही दर 15 मिनिटांनी अलर्टचे शेअर कोड " + provider +
                        " कडे पाठवा. Android मुळे तपासणीला विलंब होऊ शकतो आणि क्षणिक बदल सुटू शकतात.";
        }
        return key;
    }

    static {
        word("Markets","बाज़ार","बाजार");
        word("Watchlist","वॉचलिस्ट","वॉचलिस्ट");
        word("Alerts","अलर्ट","अलर्ट");
        word("Explore","खोजें","शोधा");
        word("Settings","सेटिंग्स","सेटिंग्ज");
        word("Display","डिस्प्ले","डिस्प्ले");
        word("Appearance","थीम","थीम");
        word("Language","भाषा","भाषा");
        word("Start screen","पहली स्क्रीन","सुरुवातीची स्क्रीन");
        word("Home screen widget","होम स्क्रीन विजेट","होम स्क्रीन विजेट");
        word("Watchlists","वॉचलिस्ट","वॉचलिस्ट");
        word("Watch your favourites","अपने पसंदीदा शेयर देखें","आवडते शेअर पाहा");
        word("Explore price history","पुराने भाव देखें","मागील भाव पाहा");
        word("Stay up to date","नई जानकारी पाते रहें","नवीन माहिती मिळवा");
        word("Hold to delete","हटाने के लिए दबाए रखें","हटवण्यासाठी दाबून ठेवा");
        word("This removes the price alert from this device.","इस डिवाइस से भाव का अलर्ट हट जाएगा।","या डिव्हाइसवरून किमतीचा अलर्ट हटवला जाईल.");
        word("Save %s to watchlist","%s को वॉचलिस्ट में जोड़ें","%s वॉचलिस्टमध्ये जतन करा");
        word("Remove %s from watchlist","%s को वॉचलिस्ट से हटाएँ","%s वॉचलिस्टमधून हटवा");
        word("Tap a heart to save a stock in the current watchlist. Switch lists or create another from the list name.",
                "अपनी वॉचलिस्ट में शेयर सहेजने के लिए दिल के निशान पर टैप करें। सूची बदलने या नई सूची बनाने के लिए उसके नाम पर टैप करें।",
                "सध्याच्या वॉचलिस्टमध्ये शेअर जतन करण्यासाठी हृदयाच्या चिन्हावर टॅप करा. यादी बदलण्यासाठी किंवा नवीन यादी तयार करण्यासाठी तिच्या नावावर टॅप करा.");
        word("Open a stock to inspect prices, switch to candles or compare two companies across the same dates.",
                "भाव देखने के लिए शेयर खोलें। कैंडल चार्ट चुनें या एक ही अवधि में दो कंपनियों के भावों की तुलना करें।",
                "भाव पाहण्यासाठी शेअर उघडा. कँडल चार्ट निवडा किंवा एकाच कालावधीत दोन कंपन्यांच्या भावांची तुलना करा.");
        word("Pin your watchlist to the home screen or set an alert. Prices may be delayed. Check the time beside each quote.",
                "होम स्क्रीन पर वॉचलिस्ट जोड़ें या अलर्ट लगाएँ। भाव मिलने में देर हो सकती है। हर भाव के साथ दिया समय देखें।",
                "होम स्क्रीनवर वॉचलिस्ट जोडा किंवा अलर्ट लावा. भाव उशिराने मिळू शकतात. प्रत्येक भावासोबत दिलेली वेळ पाहा.");
        word("Save to a file or cloud drive","फ़ाइल या क्लाउड ड्राइव में सहेजें","फाइल किंवा क्लाउड ड्राइव्हवर जतन करा");
        word("Merge a saved file","सहेजी गई फ़ाइल की सूचियाँ जोड़ें","जतन केलेल्या फाइलमधील याद्या जोडा");
        word("Hosted service","होस्ट की गई सेवा","होस्ट केलेली सेवा");
        word("Optional HTTPS connection","वैकल्पिक HTTPS कनेक्शन","पर्यायी HTTPS जोडणी");
        word("Choose where to share a report","रिपोर्ट कहाँ भेजनी है, चुनें","अहवाल कुठे पाठवायचा ते निवडा");
        word("Licences","लाइसेंस","परवाने");
        word("List name","सूची का नाम","यादीचे नाव");
        word("Describe the problem","समस्या का विवरण दें","समस्येचे वर्णन करा");
        word("Disconnect","कनेक्शन बंद करें","जोडणी बंद करा");
        word("No complete candles for this period. Try 1M or use Line.",
                "इस अवधि का पूरा कैंडल डेटा उपलब्ध नहीं है। 1M या रेखा चुनें।",
                "या कालावधीसाठी कँडलचा संपूर्ण डेटा उपलब्ध नाही. 1M किंवा रेषा निवडा.");
        word("Too few shared observations. Try another period.",
                "तुलना के लिए एक ही समय के पर्याप्त भाव नहीं हैं। दूसरी अवधि चुनें।",
                "तुलनेसाठी एकाच वेळेचे पुरेसे भाव नाहीत. दुसरा कालावधी निवडा.");
        word("New watchlist","नई वॉचलिस्ट","नवी वॉचलिस्ट");
        word("Rename","नाम बदलें","नाव बदला");
        word("Delete","हटाएँ","हटवा");
        word("Cancel","रद्द करें","रद्द करा");
        word("Save","सहेजें","जतन करा");
        word("Create","बनाएँ","तयार करा");
        word("Add","जोड़ें","जोडा");
        word("Select a watchlist","वॉचलिस्ट चुनें","वॉचलिस्ट निवडा");
        word("Back up watchlists","वॉचलिस्ट का बैकअप लें","वॉचलिस्टचा बॅकअप घ्या");
        word("Restore watchlists","वॉचलिस्ट बहाल करें","वॉचलिस्ट पुनर्संचयित करा");
        word("Back up","बैकअप लें","बॅकअप घ्या");
        word("Restore","बहाल करें","पुनर्संचयित करा");
        word("Data and privacy","डेटा और निजता","डेटा आणि गोपनीयता");
        word("Market data","बाज़ार का डेटा","बाजाराचा डेटा");
        word("Quote server","भाव का सर्वर","भावाचा सर्व्हर");
        word("Time unavailable","समय उपलब्ध नहीं है","वेळ उपलब्ध नाही");
        word("Disconnect the current session from Market data first.",
                "पहले बाज़ार का डेटा में जाकर मौजूदा सत्र का कनेक्शन बंद करें।",
                "आधी बाजाराचा डेटा येथे जाऊन सध्याच्या सत्राची जोडणी बंद करा.");
        word("Use only a trusted TickerNest server. It receives requested symbols and supplies prices, news and events. Never enter a key here.",
                "सिर्फ़ भरोसेमंद TickerNest सर्वर चुनें। इसे माँगे गए शेयर कोड मिलते हैं और यह भाव, ख़बरें और कार्यक्रम दिखाता है। यहाँ कभी कुंजी न लिखें।",
                "फक्त विश्वासार्ह TickerNest सर्व्हर निवडा. त्याला मागवलेले शेअर कोड मिळतात आणि तो भाव, बातम्या आणि कार्यक्रम पुरवतो. इथे कधीही की लिहू नका.");
        word("Enter an HTTPS address","HTTPS पता दर्ज करें","HTTPS पत्ता लिहा");
        word("Manage watchlists","वॉचलिस्ट सँभालें","वॉचलिस्ट व्यवस्थापित करा");
        word("Delete %s?","%s हटाएँ?","%s काढायची?");
        word("This removes the list and its saved stocks from this device.",
                "इस डिवाइस से सूची और इसमें सहेजे गए शेयर हट जाएँगे।",
                "या डिव्हाइसवरून यादी आणि त्यात जतन केलेले शेअर काढले जातील.");
        word("Enter a unique name","कोई अलग नाम दर्ज करें","वेगळे नाव लिहा");
        word("No file picker available.","फ़ाइल चुनने की सुविधा उपलब्ध नहीं है।","फाइल निवडण्याची सुविधा उपलब्ध नाही.");
        word("Watchlists saved.","वॉचलिस्ट सहेज ली गईं।","वॉचलिस्ट जतन केल्या.");
        word("Merge this file into your watchlists? Existing symbols will be kept.",
                "इस फ़ाइल की सूचियाँ अपनी वॉचलिस्ट में जोड़ें? मौजूदा शेयर कोड बने रहेंगे।",
                "या फाइलमधील याद्या तुमच्या वॉचलिस्टमध्ये जोडायच्या? सध्याचे शेअर कोड तसेच राहतील.");
        word("Restored lists","बहाल की गई सूचियाँ","पुनर्संचयित याद्या");
        word("Invalid watchlist file","अमान्य वॉचलिस्ट फ़ाइल","अवैध वॉचलिस्ट फाइल");
        word("Could not access the selected file.","चुनी गई फ़ाइल नहीं खुली।","निवडलेली फाइल उघडता आली नाही.");
        word("Privacy","निजता","गोपनीयता");
        word("Full privacy policy","पूरी निजता नीति","संपूर्ण गोपनीयता धोरण");
        word("No browser available.","कोई ब्राउज़र उपलब्ध नहीं है।","ब्राउझर उपलब्ध नाही.");
        word("Help","सहायता","मदत");
        word("Prices may be delayed.","भाव मिलने में देर हो सकती है।","भाव उशिराने मिळू शकतात.");
        word("The widget shows your list name and up to three stocks on the home screen. It requests prices from %s even when the app is closed. Remove the widget to stop its updates.",
                "विजेट होम स्क्रीन पर आपकी सूची का नाम और ज़्यादा से ज़्यादा तीन शेयर दिखाता है। ऐप बंद होने पर भी यह %s से भाव माँगता है। अपडेट रोकने के लिए विजेट हटाएँ।",
                "विजेट होम स्क्रीनवर तुमच्या यादीचे नाव आणि जास्तीत जास्त तीन शेअर दाखवते. अ‍ॅप बंद असतानाही ते %s कडून भाव मागवते. अपडेट थांबवण्यासाठी विजेट काढा.");
        word("TickerNest works without an account. It has no advertising or analytics SDK.",
                "TickerNest के लिए खाता ज़रूरी नहीं है। इसमें विज्ञापन या उपयोग के विश्लेषण का कोई SDK नहीं है।",
                "TickerNest साठी खाते आवश्यक नाही. यात जाहिराती किंवा वापराचे विश्लेषण करणारे SDK नाही.");
        word("On this device","इस डिवाइस पर","या डिव्हाइसवर");
        word("Lists, alert rules and settings stay here until you change or erase them. Search remembers up to six symbols you open. Tap Clear in Search to remove them. Typed queries are never saved.",
                "आपकी सूचियाँ, अलर्ट के नियम और सेटिंग्स तब तक यहाँ रहते हैं जब तक आप इन्हें बदलते या मिटाते नहीं हैं। खोज से खोले गए छह शेयर कोड तक सहेजे जाते हैं। इन्हें मिटाने के लिए खोज में हटाएँ पर टैप करें। खोज में टाइप किए शब्द सहेजे नहीं जाते।",
                "याद्या, अलर्टचे नियम आणि सेटिंग्ज तुम्ही बदलेपर्यंत किंवा मिटवेपर्यंत इथे राहतात. शोधातून उघडलेले जास्तीत जास्त सहा शेअर कोड जतन होतात. ते मिटवण्यासाठी शोधामध्ये काढा वर टॅप करा. शोधताना लिहिलेले शब्द जतन होत नाहीत.");
        word("New quotes replace saved prices. The app can reuse the company directory for 24 hours and up to 16 multi-day charts for seven days. Clear saved charts in Settings.",
                "नए भाव सहेजे गए भाव की जगह लेते हैं। ऐप 24 घंटे तक कंपनियों की सूची और सात दिन तक अधिकतम 16 बहुदिवसीय चार्ट दोबारा इस्तेमाल कर सकता है। सेटिंग्स में सहेजे गए चार्ट हटाएँ।",
                "नवीन भाव जतन केलेल्या भावांची जागा घेतात. अ‍ॅप 24 तास कंपन्यांची यादी आणि सात दिवस जास्तीत जास्त 16 बहुदिवसीय चार्ट पुन्हा वापरू शकते. सेटिंग्जमधून जतन केलेले चार्ट काढा.");
        word("%s receives your IP address, request times and the symbols and periods you request. List names and alert targets stay on your phone. Mini charts request a month of prices for visible stocks.",
                "%s को आपका IP पता, अनुरोध का समय, शेयर कोड और चुनी गई अवधि मिलती है। सूची के नाम और अलर्ट के लक्ष्य आपके फ़ोन पर रहते हैं। छोटे चार्ट स्क्रीन पर दिख रहे शेयरों के एक महीने के भाव माँगते हैं।",
                "%s ला तुमचा IP पत्ता, विनंतीची वेळ, शेअर कोड आणि निवडलेला कालावधी मिळतो. यादीची नावे आणि अलर्टची उद्दिष्टे तुमच्या फोनवर राहतात. छोटे चार्ट स्क्रीनवर दिसणाऱ्या शेअरचे एक महिन्याचे भाव मागवतात.");
        word("The app saves your chosen quote server address. A personal feed key goes to the address you enter and stays in memory for that session. NSE India supplies the directory when no server is set.",
                "ऐप आपके चुने हुए भाव सर्वर का पता सहेजता है। निजी फ़ीड की कुंजी आपके दर्ज किए गए पते पर भेजी जाती है और उस सत्र तक मेमोरी में रहती है। सर्वर न चुनने पर NSE India से कंपनियों की सूची मिलती है।",
                "अ‍ॅप तुम्ही निवडलेल्या भाव सर्व्हरचा पत्ता जतन करते. वैयक्तिक फीडची की तुम्ही दिलेल्या पत्त्यावर पाठवली जाते आणि त्या सत्रापुरती मेमरीत राहते. सर्व्हर निवडला नसल्यास NSE India कंपन्यांची यादी पुरवते.");
        word("Widgets and enabled background checks can request prices from %s while the app is closed. Remove widgets and turn off background checks in Alerts to stop these requests.",
                "ऐप बंद होने पर भी विजेट और चालू बैकग्राउंड जाँच %s से भाव माँग सकते हैं। इन्हें रोकने के लिए विजेट हटाएँ और अलर्ट में बैकग्राउंड जाँच बंद करें।",
                "अ‍ॅप बंद असतानाही विजेट आणि चालू असलेली पार्श्वभूमीतील तपासणी %s कडून भाव मागवू शकतात. हे थांबवण्यासाठी विजेट काढा आणि अलर्टमध्ये पार्श्वभूमीतील तपासणी बंद करा.");
        word("Others can see widget prices on your home screen and may see alerts on your lock screen.",
                "दूसरे लोग आपकी होम स्क्रीन पर विजेट के भाव और लॉक स्क्रीन पर अलर्ट देख सकते हैं।",
                "इतरांना तुमच्या होम स्क्रीनवर विजेटमधील भाव आणि लॉक स्क्रीनवर अलर्ट दिसू शकतात.");
        word("Files and feedback","फ़ाइलें और सुझाव","फाइल आणि अभिप्राय");
        word("Backups contain list names and symbols in plain text. Your storage provider controls its copies. External links open websites with their own privacy policies.",
                "बैकअप में सूची के नाम और शेयर कोड सादे टेक्स्ट में होते हैं। आपका स्टोरेज प्रदाता अपनी कॉपी संभालता है। बाहरी लिंक से खुलने वाली वेबसाइटों की अपनी निजता नीतियाँ हैं।",
                "बॅकअपमध्ये यादीची नावे आणि शेअर कोड साध्या मजकुरात असतात. स्टोरेज पुरवठादार त्याच्या प्रती सांभाळतो. बाहेरील लिंकवरून उघडणाऱ्या वेबसाइटची स्वतःची गोपनीयता धोरणे असतात.");
        word("Only the latest crash summary is kept locally. It contains the error type and code location when available. You decide whether to include it in feedback.",
                "सिर्फ़ सबसे हाल के क्रैश का सारांश इस डिवाइस पर रहता है। इसमें गड़बड़ी का प्रकार और उपलब्ध होने पर कोड में उसकी जगह दर्ज रहती है। इसे सुझाव के साथ भेजना है या नहीं, आप चुनते हैं।",
                "फक्त शेवटच्या क्रॅशचा सारांश या डिव्हाइसवर राहतो. त्यात त्रुटीचा प्रकार आणि उपलब्ध असल्यास कोडमधील ठिकाण नोंदवले जाते. तो अभिप्रायासोबत पाठवायचा का हे तुम्ही ठरवता.");
        word("Erase app data in Settings resets this device’s copy. Exported files and feedback already shared stay with their recipients.",
                "सेटिंग्स में ऐप डेटा मिटाएँ चुनने से इस डिवाइस पर ऐप रीसेट होता है। निर्यात की गई फ़ाइलें और पहले भेजे सुझाव उनके प्राप्तकर्ताओं के पास रहते हैं।",
                "सेटिंग्जमध्ये अ‍ॅपचा डेटा मिटवा निवडल्यास या डिव्हाइसवरील अ‍ॅप रीसेट होते. निर्यात केलेल्या फाइल आणि आधी पाठवलेला अभिप्राय ज्यांना दिला आहे त्यांच्याकडे राहतात.");
        word("Contact","संपर्क","संपर्क");
        word("Clear crash report","क्रैश रिपोर्ट हटाएँ","क्रॅश अहवाल काढा");
        word("Crash report cleared.","क्रैश रिपोर्ट हटा दी गई।","क्रॅश अहवाल काढला.");
        word("Erase app data","ऐप डेटा मिटाएँ","अ‍ॅपचा डेटा मिटवा");
        word("Reset TickerNest on this device","इस डिवाइस पर TickerNest रीसेट करें","या डिव्हाइसवर TickerNest रीसेट करा");
        word("Erase app data?","ऐप डेटा मिटाएँ?","अ‍ॅपचा डेटा मिटवायचा?");
        word("This permanently deletes watchlists, alerts, settings, saved prices, charts and diagnostics on this device. Android clears notifications, resets permissions and closes TickerNest.",
                "इस डिवाइस से वॉचलिस्ट, अलर्ट, सेटिंग्स, सहेजे गए भाव, चार्ट और गड़बड़ी की जानकारी हमेशा के लिए मिट जाएँगे। Android सूचनाएँ हटाकर अनुमतियाँ रीसेट करेगा और TickerNest बंद हो जाएगा।",
                "या डिव्हाइसवरील वॉचलिस्ट, अलर्ट, सेटिंग्ज, जतन केलेले भाव, चार्ट आणि त्रुटींची माहिती कायमची मिटवली जाईल. Android सूचना काढेल, परवानग्या रीसेट करेल आणि TickerNest बंद होईल.");
        word("Back up your lists first if needed. Exported files and feedback already shared are unaffected. This cannot be undone.",
                "ज़रूरत हो तो पहले अपनी सूचियों का बैकअप लें। निर्यात की गई फ़ाइलों और पहले भेजे सुझावों पर असर नहीं पड़ेगा। यह कार्रवाई वापस नहीं ली जा सकती।",
                "गरज असल्यास आधी याद्यांचा बॅकअप घ्या. निर्यात केलेल्या फाइल आणि आधी पाठवलेल्या अभिप्रायावर परिणाम होणार नाही. ही कृती पूर्ववत करता येणार नाही.");
        word("Erase","मिटाएँ","मिटवा");
        word("Android could not start the reset. Check TickerNest storage in Android settings.",
                "Android रीसेट शुरू नहीं कर सका। Android सेटिंग्स में TickerNest का स्टोरेज जाँचें।",
                "Android रीसेट सुरू करू शकले नाही. Android सेटिंग्जमध्ये TickerNest चे स्टोरेज तपासा.");
        word("Leave out passwords, keys and private information. Review the recipient before sending.",
                "पासवर्ड, कुंजी और निजी जानकारी न लिखें। भेजने से पहले प्राप्तकर्ता जाँचें।",
                "पासवर्ड, की आणि खासगी माहिती लिहू नका. पाठवण्यापूर्वी प्राप्तकर्ता तपासा.");
        word("Include crash report","क्रैश रिपोर्ट शामिल करें","क्रॅश अहवाल जोडा");
        word("Crash report","क्रैश रिपोर्ट","क्रॅश अहवाल");
        word("Share","साझा करें","शेअर करा");
        word("Email","ईमेल","ईमेल");
        word("No email app available. Try Share.","ईमेल ऐप उपलब्ध नहीं है। साझा करें आज़माएँ।","ईमेल अ‍ॅप उपलब्ध नाही. शेअर करा वापरून पाहा.");
        word("No sharing app available.","साझा करने के लिए कोई ऐप उपलब्ध नहीं है।","शेअर करण्यासाठी अ‍ॅप उपलब्ध नाही.");
        word("Unable to open licences.","लाइसेंस नहीं खुल सके।","परवाने उघडता आले नाहीत.");
        word("Track Indian stocks and indices. Prices may be delayed. Check the source and time on each quote. TickerNest provides information only and offers no trading or investment advice.",
                "भारतीय शेयरों और सूचकांकों पर नज़र रखें। भाव मिलने में देरी हो सकती है। हर भाव का स्रोत और समय जाँचें। TickerNest केवल जानकारी देता है। यह ट्रेडिंग या निवेश की सलाह नहीं देता।",
                "भारतीय शेअर आणि निर्देशांकांचा मागोवा घ्या. भाव उशिराने मिळू शकतात. प्रत्येक भावाचा स्रोत आणि वेळ तपासा. TickerNest केवळ माहिती देते. ते व्यवहार किंवा गुंतवणुकीचा सल्ला देत नाही.");
        word("Send feedback","सुझाव भेजें","अभिप्राय पाठवा");
        word("About","ऐप के बारे में","अ‍ॅपविषयी");
        word("System","सिस्टम","सिस्टम");
        word("Light","हल्की","फिकट");
        word("Dark","गहरी","गडद");
        word("Heatmap","हीटमैप","हीटमॅप");
        word("News","समाचार","बातम्या");
        word("Calendar","कैलेंडर","दिनदर्शिका");
        word("Featured","प्रमुख","निवडक");
        word("Favourites","पसंदीदा","आवडते");
        word("Tutorial","ऐप का परिचय","अ‍ॅपची ओळख");
        word("Next","आगे","पुढे");
        word("Done","हो गया","पूर्ण");
        word("Skip","छोड़ें","वगळा");
        word("Market news","बाज़ार की ख़बरें","बाजाराच्या बातम्या");
        word("Market calendar","बाज़ार कैलेंडर","बाजार दिनदर्शिका");
        word("Sector view","क्षेत्र के अनुसार","क्षेत्रानुसार");
        word("Saved prices","सहेजे गए भाव","जतन केलेले भाव");
        word("Cached","सहेजे गए","जतन केलेले");
        word("1–3 min delay","1–3 मिनट देरी","1–3 मिनिटे विलंब");
        word("1 day","1 दिन","1 दिवस");
        word("1 month","1 महीना","1 महिना");
        word("Loading price history…","पुराने भाव लोड हो रहे हैं…","मागील भाव लोड होत आहेत…");
        word("No price history for this period","इस अवधि के भाव उपलब्ध नहीं हैं","या कालावधीतील भाव उपलब्ध नाहीत");
        word("Try another range or refresh.","दूसरी अवधि चुनें या रीफ़्रेश करें।","दुसरा कालावधी निवडा किंवा रीफ्रेश करा.");
        word("Intraday prices","दिन के भाव","दिवसभरातील भाव");
        word("Opening price and snapshots collected while the app is open.",
                "शुरुआती भाव और ऐप खुले रहने के दौरान दर्ज भाव।",
                "सुरुवातीचा भाव आणि अ‍ॅप उघडे असताना नोंदवलेले भाव.");
        word("Daily closing prices","रोज़ के बंद भाव","दररोजचे बंद भाव");
        word("Weekly closing prices","साप्ताहिक बंद भाव","साप्ताहिक बंद भाव");
        word("Prices are unadjusted for corporate actions.",
                "कंपनी की कार्रवाइयों के अनुसार भाव समायोजित नहीं हैं।",
                "कंपनीच्या निर्णयांनुसार भाव समायोजित केलेले नाहीत.");
        word("Refresh market data","बाज़ार का डेटा रीफ़्रेश करें","बाजाराचा डेटा रीफ्रेश करा");
        word("Search stocks","शेयर खोजें","शेअर शोधा");
        word("Add to watchlist","वॉचलिस्ट में जोड़ें","वॉचलिस्टमध्ये जोडा");
        word("New price alert","नया भाव अलर्ट","नवीन भाव अलर्ट");
        word("Switch theme","थीम बदलें","थीम बदला");
        word("Server feed","सर्वर डेटा","सर्व्हर डेटा");
        word("Retrying…","फिर से कोशिश हो रही है…","पुन्हा प्रयत्न सुरू आहे…");
        word("Retry","फिर कोशिश करें","पुन्हा प्रयत्न करा");
        word("Market open","बाज़ार खुला है","बाजार सुरू");
        word("Market closed","बाज़ार बंद है","बाजार बंद");
        word("Feed unavailable","डेटा उपलब्ध नहीं","डेटा उपलब्ध नाही");
        word("Updating prices…","भाव अपडेट हो रहे हैं…","भाव अपडेट होत आहेत…");
        word("Close","बंद करें","बंद करा");
        word("Latest quote","ताज़ा भाव","ताजा भाव");
        word("Quotes refresh every 5 seconds. Exchange coverage and delays depend on your subscription.",
                "भाव हर 5 सेकंड में रीफ़्रेश होते हैं। एक्सचेंज की उपलब्धता और देरी आपकी सदस्यता पर निर्भर हैं।",
                "भाव दर 5 सेकंदांनी रीफ्रेश होतात. एक्सचेंजची उपलब्धता आणि विलंब तुमच्या सदस्यत्वावर अवलंबून आहेत.");
        word("Prices refresh every minute with a 1–3 minute delay. SENSEX and faster quotes require a compatible Global Datafeeds subscription.",
                "भाव हर मिनट रीफ़्रेश होते हैं और 1–3 मिनट देर से मिलते हैं। SENSEX और तेज़ अपडेट के लिए उपयुक्त Global Datafeeds सदस्यता चाहिए।",
                "भाव दर मिनिटाला रीफ्रेश होतात आणि 1–3 मिनिटे उशिराने मिळतात. SENSEX आणि जलद अद्यतनांसाठी योग्य Global Datafeeds सदस्यत्व आवश्यक आहे.");
        word("Manage connection","कनेक्शन सेटिंग्स","कनेक्शन सेटिंग्ज");
        word("Connect Global Datafeeds","Global Datafeeds से जुड़ें","Global Datafeeds जोडा");
        word("Connect","जुड़ें","जोडा");
        word("Stocks","शेयर","शेअर");
        word("All","सभी","सर्व");
        word("Gainers","तेज़ी","वाढ");
        word("Losers","गिरावट","घसरण");
        word("Updating…","अपडेट हो रहा है…","अपडेट होत आहे…");
        word("Quotes unavailable","भाव उपलब्ध नहीं","भाव उपलब्ध नाहीत");
        word("Quote unavailable","भाव उपलब्ध नहीं","भाव उपलब्ध नाही");
        word("History unavailable","पुराने भाव उपलब्ध नहीं","मागील भाव उपलब्ध नाहीत");
        word("Back","वापस","मागे");
        word("Choose a stock or index","शेयर या सूचकांक चुनें","शेअर किंवा निर्देशांक निवडा");
        word("Search stocks or indices","शेयर या सूचकांक खोजें","शेअर किंवा निर्देशांक शोधा");
        word("Clear search","खोज साफ़ करें","शोध पुसा");
        word("No matching stocks or indices","कोई शेयर या सूचकांक नहीं मिला","शेअर किंवा निर्देशांक सापडला नाही");
        word("Full directory unavailable","पूरी सूची उपलब्ध नहीं","संपूर्ण यादी उपलब्ध नाही");
        word("Tap to retry","फिर कोशिश के लिए टैप करें","पुन्हा प्रयत्नासाठी टॅप करा");
        word("Stocks and indices","शेयर और सूचकांक","शेअर आणि निर्देशांक");
        word("Save your first stock","पहला शेयर सहेजें","पहिला शेअर जतन करा");
        word("No matching stocks","कोई शेयर नहीं मिला","शेअर सापडला नाही");
        word("Tap a heart to add a stock to your watchlist.",
                "वॉचलिस्ट में शेयर जोड़ने के लिए दिल के निशान पर टैप करें।",
                "वॉचलिस्टमध्ये शेअर जोडण्यासाठी हृदयाच्या चिन्हावर टॅप करा.");
        word("Try a different filter.","दूसरा फ़िल्टर चुनें।","दुसरा फिल्टर निवडा.");
        word("Find stocks","शेयर खोजें","शेअर शोधा");
        word("Undo","वापस लें","पूर्ववत");
        word("Set price alert","भाव का अलर्ट लगाएँ","भावाचा अलर्ट लावा");
        word("Refresh prices","भाव रीफ़्रेश करें","भाव रीफ्रेश करा");
        word("Loading quote…","भाव लोड हो रहा है…","भाव लोड होत आहे…");
        word("Session details","सत्र का विवरण","सत्राचा तपशील");
        word("Open","शुरुआती भाव","सुरुवातीचा भाव");
        word("Previous close","पिछला बंद भाव","मागील बंद भाव");
        word("High","उच्चतम","सर्वाधिक");
        word("Low","न्यूनतम","सर्वात कमी");
        word("Line","रेखा","रेषा");
        word("Candles","कैंडल","कँडल");
        word("Compare","तुलना","तुलना");
        word("Compare with","तुलना करें","तुलना करा");
        word("Search by name or symbol","नाम या कोड से खोजें","नाव किंवा कोडने शोधा");
        word("No matches","कुछ नहीं मिला","काहीही सापडले नाही");
        word("Touch a candle for open, high, low and close.",
                "शुरुआती, उच्चतम, न्यूनतम और बंद भाव के लिए कैंडल छुएँ।",
                "सुरुवातीचा, सर्वाधिक, किमान आणि बंद भाव पाहण्यासाठी कँडलला स्पर्श करा.");
        word("Price change from the first shared observation. Only matching dates are shown.",
                "बदलाव की गणना पहली साझा तारीख से हुई है। सिर्फ़ साझा तारीखें दिखाई गई हैं।",
                "बदल पहिल्या समान तारखेपासून मोजला आहे. फक्त समान तारखा दाखवल्या आहेत.");
        word("Company profile","कंपनी का विवरण","कंपनीचा तपशील");
        word("Index profile","सूचकांक का विवरण","निर्देशांकाचा तपशील");
        word("52-week high","52 हफ़्तों का उच्चतम","52 आठवड्यांतील उच्चांक");
        word("52-week low","52 हफ़्तों का न्यूनतम","52 आठवड्यांतील नीचांक");
        word("30-day change","30 दिनों का बदलाव","30 दिवसांतील बदल");
        word("Volume","कारोबार की मात्रा","व्यवहाराचे प्रमाण");
        word("Range high","अवधि का उच्चतम","कालावधीतील उच्चांक");
        word("Range low","अवधि का न्यूनतम","कालावधीतील नीचांक");
        word("First close","पहला बंद भाव","पहिला बंद भाव");
        word("Last close","अंतिम बंद भाव","शेवटचा बंद भाव");
        word("Average volume","औसत मात्रा","सरासरी प्रमाण");
        word("Price alerts","भाव के अलर्ट","भावाचे अलर्ट");
        word("Price alert","भाव का अलर्ट","भावाचा अलर्ट");
        word("No price alerts yet","अभी कोई अलर्ट नहीं","अद्याप अलर्ट नाही");
        word("Choose a stock and set a target price.","शेयर चुनें और भाव तय करें।","शेअर निवडा आणि अपेक्षित भाव ठरवा.");
        word("Choose a stock","शेयर चुनें","शेअर निवडा");
        word("Create alert","अलर्ट बनाएँ","अलर्ट तयार करा");
        word("Phone notifications","फ़ोन पर सूचनाएँ","फोनवरील सूचना");
        word("Each alert fires once. Enable notifications for alerts outside the app.",
                "हर अलर्ट एक ही बार आता है। ऐप के बाहर अलर्ट पाने के लिए सूचनाएँ चालू करें।",
                "प्रत्येक अलर्ट एकदाच येतो. अ‍ॅपबाहेर अलर्ट मिळवण्यासाठी सूचना सुरू करा.");
        word("Turn off phone notifications","फ़ोन की सूचनाएँ बंद करें","फोनवरील सूचना बंद करा");
        word("Enable phone notifications","फ़ोन की सूचनाएँ चालू करें","फोनवरील सूचना सुरू करा");
        word("Background checks","बैकग्राउंड में जाँच","पार्श्वभूमीतील तपासणी");
        word("Stop background checks","बैकग्राउंड जाँच रोकें","पार्श्वभूमीतील तपासणी थांबवा");
        word("Enable background checks","बैकग्राउंड जाँच चालू करें","पार्श्वभूमीतील तपासणी सुरू करा");
        word("Price alert removed.","अलर्ट हटा दिया गया।","अलर्ट हटवला.");
        word("At or above","बराबर या ऊपर","समान किंवा जास्त");
        word("At or below","बराबर या नीचे","समान किंवा कमी");
        word("Triggered","अलर्ट आया","अलर्ट आला");
        word("Active","सक्रिय","सक्रिय");
        word("Create price alert","भाव का अलर्ट बनाएँ","भावाचा अलर्ट तयार करा");
        word("Close price alert","अलर्ट बंद करें","अलर्ट बंद करा");
        word("Current quote","मौजूदा भाव","सध्याचा भाव");
        word("Current quote unavailable","मौजूदा भाव उपलब्ध नहीं","सध्याचा भाव उपलब्ध नाही");
        word("Condition","शर्त","अट");
        word("Target level (points)","तय स्तर (अंक)","अपेक्षित पातळी (अंक)");
        word("Target price (₹)","तय भाव (₹)","अपेक्षित भाव (₹)");
        word("Fires once while Stock Tracker checks quotes.",
                "भाव की जाँच के दौरान शर्त पूरी होने पर एक बार सूचना मिलेगी।",
                "भाव तपासताना अट पूर्ण झाल्यास एकदा सूचना मिळेल.");
        word("Price alert saved.","भाव का अलर्ट सहेजा गया।","भावाचा अलर्ट जतन केला.");
        word("Save price alert","अलर्ट सहेजें","अलर्ट जतन करा");
        word("Edit alert","अलर्ट बदलें","अलर्ट बदला");
        word("Save changes","बदलाव सहेजें","बदल जतन करा");
        word("Pause","रोकें","थांबवा");
        word("Resume","फिर शुरू करें","पुन्हा सुरू करा");
        word("Paused","रुका हुआ","थांबवले");
        word("Re-arm","फिर सक्रिय करें","पुन्हा सक्रिय करा");
        word("Edit and re-arm","बदलकर फिर सक्रिय करें","बदलून पुन्हा सक्रिय करा");
        word("Already saved for this stock.","इस शेयर के लिए यह अलर्ट पहले से है।","या शेअरसाठी हा अलर्ट आधीच आहे.");
        word("This alert stays paused until you resume it.","फिर से शुरू करने तक यह अलर्ट रुका रहेगा।","तुम्ही पुन्हा सुरू करेपर्यंत हा अलर्ट बंद राहील.");
        word("Checks for a new quote after you save.","सहेजने के बाद नया भाव आने पर जाँच होगी।","जतन केल्यावर नवीन भाव आल्यावर तपासणी होईल.");
        word("Alert paused.","अलर्ट रोका गया।","अलर्ट थांबवला.");
        word("Alert resumed.","अलर्ट फिर शुरू हुआ।","अलर्ट पुन्हा सुरू झाला.");
        word("Alert re-armed.","अलर्ट फिर सक्रिय हुआ।","अलर्ट पुन्हा सक्रिय केला.");
        word("Alert updated.","अलर्ट बदल दिया गया।","अलर्ट बदलला.");
        word("Enter a positive target with up to two decimal places.","शून्य से बड़ा लक्ष्य लिखें। दशमलव के बाद अधिकतम दो अंक रखें।","शून्यापेक्षा मोठे लक्ष्य द्या. दशांशानंतर जास्तीत जास्त दोन अंक ठेवा.");
        word("Custom order","अपना क्रम","स्वतःचा क्रम");
        word("Custom","अपना क्रम","स्वतःचा क्रम");
        word("Name A–Z","नाम A–Z","नाव A–Z");
        word("Sort watchlist","वॉचलिस्ट का क्रम","वॉचलिस्टचा क्रम");
        word("Day change · highest first","दैनिक बदलाव · सबसे अधिक पहले","दैनिक बदल · सर्वाधिक आधी");
        word("Day change · lowest first","दैनिक बदलाव · सबसे कम पहले","दैनिक बदल · सर्वात कमी आधी");
        word("Price · highest first","भाव · सबसे अधिक पहले","भाव · सर्वाधिक आधी");
        word("Price · lowest first","भाव · सबसे कम पहले","भाव · सर्वात कमी आधी");
        word("Price ↓","भाव ↓","भाव ↓");
        word("Price ↑","भाव ↑","भाव ↑");
        word("Day % ↓","बदलाव % ↓","बदल % ↓");
        word("Day % ↑","बदलाव % ↑","बदल % ↑");
        word("Press and hold a row to move it.","क्रम बदलने के लिए पंक्ति दबाकर खींचें।","क्रम बदलण्यासाठी ओळ दाबून धरून ओढा.");
        word("Saved chart","सहेजा हुआ चार्ट","जतन केलेला चार्ट");
        word("Clear saved charts","सहेजे गए चार्ट हटाएँ","जतन केलेले चार्ट काढा");
        word("Clear","हटाएँ","काढा");
        word("Recent searches","हाल की खोजें","अलीकडील शोध");
        word("Clear recent searches","हाल की खोजें हटाएँ","अलीकडील शोध काढा");
        word("Customize Markets","बाज़ार स्क्रीन बदलें","बाजार स्क्रीन बदला");
        word("Index, stocks and mini charts","सूचकांक, शेयर और छोटे चार्ट","निर्देशांक, शेअर आणि छोटे चार्ट");
        word("Index card","सूचकांक कार्ड","निर्देशांक कार्ड");
        word("Choose the index shown at launch.","ऐप खुलने पर कौन सा सूचकांक दिखे, चुनें।","ॲप उघडताना दिसणारा निर्देशांक निवडा.");
        word("Stocks on Markets","बाज़ार स्क्रीन के शेयर","बाजार स्क्रीनवरील शेअर");
        word("Mini charts","छोटे चार्ट","छोटे चार्ट");
        word("One month of closing prices on Markets and Watchlist.","बाज़ार और वॉचलिस्ट में एक महीने के बंद भाव।","बाजार आणि वॉचलिस्टमध्ये एका महिन्याचे बंद भाव.");
        word("Compact rows","छोटी पंक्तियाँ","लहान ओळी");
        word("Show more stocks with shorter rows.","छोटी पंक्तियों में ज़्यादा शेयर दिखाएँ।","लहान ओळींमध्ये अधिक शेअर दाखवा.");
        word("Apply changes","बदलाव लागू करें","बदल लागू करा");
        word("Restore defaults","मूल सेटिंग्स लौटाएँ","मूळ सेटिंग्ज परत आणा");
        word("Company","कंपनी","कंपनी");
        word("1M trend","1 माह","1 महिना");
        word("Price · 1D","भाव · 1 दिन","भाव · 1 दिवस");
        word("Saved charts cleared.","सहेजे गए चार्ट हटाए गए।","जतन केलेले चार्ट काढले.");
        word("No saved chart for this period","इस अवधि का चार्ट सहेजा नहीं है","या कालावधीचा चार्ट जतन केलेला नाही");
        word("Connect to load price history","पुराने भाव देखने के लिए इंटरनेट से जुड़ें।","मागील भाव पाहण्यासाठी इंटरनेटशी जोडा.");
        word("Up to 16 charts for 7 days","7 दिनों तक अधिकतम 16 चार्ट","7 दिवसांसाठी जास्तीत जास्त 16 चार्ट");
        word("Remove offline charts from this phone? Your watchlists and alerts will stay.",
            "इस फ़ोन से ऑफ़लाइन चार्ट हटाएँ? आपकी वॉचलिस्ट और अलर्ट बने रहेंगे।",
            "या फोनवरील ऑफलाइन चार्ट काढायचे? तुमच्या वॉचलिस्ट आणि अलर्ट तसेच राहतील.");
    }
}
