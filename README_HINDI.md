# Dausa Live Studio Pro — Zero-Capture Direct RTMP APK (GitHub Actions)

## 1. बिना Android Studio के APK कैसे बनाएँ?
1. GitHub पर एक नई **Repository** बनाएँ (जैसे `dausa-live-studio-apk`)।
2. इस ZIP की **सभी फ़ाइलें** (`.github/workflows/build-apk.yml` सहित) उस रिपॉजिटरी में अपलोड / Push करें।
3. GitHub में ऊपर **Actions** टैब खोलें।
4. **Build Dausa Live Studio Pro APK** वर्कफ़्लो अपने-आप चलेगा (3–5 मिनट)।
5. हरा टिक (✓) आने पर उस रन पर क्लिक करें और नीचे **Artifacts → `DausaLiveStudioPro-APK`** डाउनलोड करके अनज़िप करें — अंदर आपकी **100% असली `app-debug.apk`** फ़ाइल तैयार मिलेगी।

## 2. यह Zero-Capture Direct RTMP कैसे काम करता है?
- **कोई स्क्रीन-शेयर / Casting पॉपअप नहीं:** ऐप सीधे `masterCanvas.captureStream(30)` (1280×720) और मिक्स ऑडियो लेता है (बिल्कुल VDO.Ninja की तरह)।
- **कोई PC या Relay सर्वर नहीं:** WebCodecs (`H.264` + `AAC`) पैकेट सीधे `window.AndroidRTMP` के ज़रिए Android के नेटिव `RootEncoder (RtmpClient)` इंजन में जाते हैं और वहाँ से सीधे **Facebook (`rtmps://`), YouTube (`rtmp://`), Instagram (`rtmps://`) और Custom RTMP** पर लाइव जाते हैं।
- **Multi-Stream:** एक बार एन्कोड हुई स्ट्रीम एक साथ `FB1`, `FB2`, `YT` और `Custom/Insta` पर भेजी जाती है।

## 3. बाद में अपडेट कैसे करें?
- बस GitHub पर `app/src/main/assets/index.html` को नई फ़ाइल से बदलकर Commit करें — GitHub Actions अपने-आप नया APK बना देगा।
