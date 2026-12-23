NOT DEFTERI — KURULUM OZETI
===========================

Bu ZIP dosyasini bos bir klasore cikarttiginizda
app, build.gradle.kts, settings.gradle.kts ve gradle.properties
dogrudan en ust seviyede (tek klasorde) yer alir.

SECENEK 1 (EN KOLAY — HICBIR KOD/YAML UGRASI YOK):
1. Bilgisayariniza Android Studio kurun.
2. Android Studio'da "Open" diyerek bu klasoru secin.
3. Ust menuden: Build -> Build App Bundle(s) / APK(s) -> Build APK(s)
4. Olusan app-debug.apk dosyasini telefonunuza atip kurun.

SECENEK 2 (GITHUB ACTIONS ILE):
1. Bu klasordeki tum dosyalari (app, build.gradle.kts,
   settings.gradle.kts, gradle.properties) GitHub deponuzun
   en ust (Code) sayfasina yukleyin.
2. Actions sekmesindeki build-apk.yml calisip APK'yi hazirlar.
