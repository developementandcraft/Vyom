# Vyom — Aapka Apna Free Voice AI Phone Agent (Android 15)

Ye aapka khud ka custom Android app (**Vyom**) hai — **bina PC, bina coding, aur ₹0 kharch** karke ise GitHub par build karke apne phone mein install kar sakte ho.

## Step 1: Zip ko extract karo aur GitHub par upload karo
1. Phone ke browser mein **github.com** kholo aur ek free account banao.
2. **+ → New repository** par tap karo, naam rakho `Vyom`, **Public** select karo, aur **Create repository** daba do.
3. Repo khulne par **uploading an existing file** par tap karo aur is project ki saari files (folder structure samet, khaas kar `.github/workflows/build-apk.yml`) upload karke **Commit changes** daba do.

## Step 2: Free mein APK Banwao (GitHub Actions)
1. Apne GitHub repo mein upar **Actions** tab par tap karo.
2. **Build Vyom APK** chalega (~3 minute). Jab green tick aa jaye, us par tap karo.
3. Neeche **Artifacts** section mein **Vyom-APK** download karo → unzip karke `app-debug.apk` apne phone mein install kar lo.

## Step 3: Android 15 mein Permission ON karo
1. **Vyom** app kholo → **Enable screen control & floating orb** button dabao.
2. Agar Vyom ka switch **grey (band)** dikhe, to pehle phone ki **Settings → Apps → Vyom → upar 3 dots (⋮) → Allow restricted settings** ON karo, phir wapas aakar Accessibility ON karo.

## Step 4: Free Gemini API Key Dalo
1. Phone browser mein **Google AI Studio** kholo, apne Gmail se sign-in karo, aur free API key bana kar copy karo.
2. Vyom app mein key paste karo aur **API Key Save karo** daba do.
3. Default Gemini model `gemini-3.5-flash-lite` hai; zarurat ho to app mein model badal sakte ho.

## Step 5: Wake word chalu karo
1. **Start wake word** dabao aur microphone/notification permissions allow karo.
2. Persistent notification dikhne par **"Vyom"** bolo, phir apna command bolo. Vyom ka animated orb screen par dikhega jab Accessibility service enabled ho.
3. Listening band karne ke liye app ka **Stop listening** button ya notification ka **Stop listening** action use karo.

Android speech recognition service wake word ko continuously restart karke sunta hai; yeh dedicated wake-word hardware nahi hai, isliye battery use hoti hai aur Android/battery settings listening ko rok sakti hain. Screen ke visible text elements command ke waqt Gemini ko bheje jaate hain; screenshot nahi liya jata. **Speak once** ya text command bhi use kar sakte ho.

YouTube search commands directly YouTube results kholte hain. WhatsApp command message ko share sheet mein tayyar karti hai; WhatsApp mein sahi contact choose karke message review aur **Send** confirm karein. Android Wi-Fi/Bluetooth controls system panel kholte hain; Android app ko bina user interaction ke in radios ko toggle karne nahi deta. Floating orb screen ke kone mein tab dikhta hai jab wake-word service aur Accessibility service dono enabled hon.

## Safety Notice
Password, OTP, PIN, ya UPI/bank payment wale kaam Vyom jaanbujh kar nahi karta — ye aapke security ke liye hai. Calls ke liye bhi wo Dialer kholta hai taaki aap confirm karke call laga sako.
