# U.L.T.R.O.N 1 - Galaxy Watch

[עברית](#עברית) | [English](#english)

## עברית

אפליקציה לשעון, שמדברת עם אולטרון בטלפון. **היא לא מחליפה את אפליקציית הטלפון, ואין להתקין אותה בטלפון.**

**צריך:** Galaxy Watch4 ומעלה (Wear OS 4 ומעלה), את אותה גרסה של אולטרון בטלפון, מחשב, ורשת Wi-Fi אחת למחשב ולשעון.

1. במחשב: מורידים את **SDK Platform-Tools** מהאתר של Google (`developer.android.com/tools/releases/platform-tools`) ופותחים את הקובץ. מורידים לאותה תיקייה את הקובץ `ultron-watch` מכאן.
2. בשעון: הגדרות > מידע על השעון > פרטי תוכנה, ונוגעים 5 פעמים ב"גרסת תוכנה". ככה נפתחות "אפשרויות מפתחים".
3. בשעון: הגדרות > אפשרויות מפתחים, מפעילים "ניפוי באגים ב-ADB" ו"ניפוי באגים אלחוטי", ונוגעים ב"התאמת מכשיר חדש". השעון מראה כתובת וקוד.
4. במחשב: פותחים חלון פקודות בתיקייה של Platform-Tools וכותבים, עם המספרים שהשעון מראה:
   - `adb pair הכתובת-של-ההתאמה` ואז את הקוד
   - `adb connect הכתובת-שבמסך-ניפוי-באגים-אלחוטי` (מספר אחר אחרי הנקודתיים)
   - `adb install -r ultron-watch-הגרסה.apk`
5. בטלפון: אולטרון > הגדרות > תוספות חכמות > **אולטרון בשעון**.
6. בסוף מכבים בשעון את "ניפוי באגים אלחוטי".

## English

An app for the watch that talks to Ultron on the phone. **It does not replace the phone app. Do not install it on the phone.**

**Needs:** a Galaxy Watch4 or newer (Wear OS 4 or newer), the same version of Ultron on the phone, a computer, and one Wi-Fi network for the computer and the watch.

1. On the computer: download **SDK Platform-Tools** from Google's site (`developer.android.com/tools/releases/platform-tools`) and unzip it. Put the `ultron-watch` file from here in the same folder.
2. On the watch: Settings > About watch > Software information, and tap "Software version" 5 times. This opens "Developer options".
3. On the watch: Settings > Developer options. Turn on "ADB debugging" and "Wireless debugging", and tap "Pair new device". The watch shows an address and a code.
4. On the computer: open a command window in the Platform-Tools folder and type, with the numbers on the watch:
   - `adb pair PAIRING-ADDRESS`, then the code
   - `adb connect ADDRESS-ON-THE-WIRELESS-DEBUGGING-SCREEN` (it has another number after the colon)
   - `adb install -r ultron-watch-VERSION.apk`
5. On the phone: Ultron > Settings > Smart extras > **Ultron on the watch**.
6. At the end, turn "Wireless debugging" off on the watch.
