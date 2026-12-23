# Shabbat, holidays and fasts (stage 22)

Checked on 2026-12-23.

| Source | Free | Key | Offline | License | Decision |
|---|---|---|---|---|---|
| Android's own Hebrew calendar (`android.icu.util.HebrewCalendar`) and our sunset formula (NOAA) | yes | no | yes | part of Android | **Used** |
| KosherJava `zmanim` 3.1.0 | yes | no | yes | LGPL 2.1 | Only in the tests, to check our own times |
| Hebcal REST API | its official client library is free (BSD) | not checked | no | the calendar library is GPL 2 | Not used. Its website could not be opened from the build machine, and it needs internet |

## What is computed

- Calendar of Israel: one day of a holiday, two for Rosh Hashanah.
- Candle lighting: 18 minutes before sunset, 40 in Jerusalem, 30 in Haifa and Zikhron Yaakov. These are the common customs. Some cities and communities do it differently.
- The end of Shabbat and holidays: the sun is 8.5 degrees below the horizon.
- Fasts: from dawn (16.1 degrees) to 7.083 degrees after sunset. Tisha B'Av starts at sunset, Yom Kippur with the candles. A fast on Shabbat moves by the rules.
- Sunset is at sea level. Mountains and high buildings are not counted.
- Holocaust, Memorial and Independence Day move away from Shabbat by the rules of today.

## Checks

`JewishDaysTest` compares every day from 2020 to 2059 with KosherJava: the same holidays, fasts, Rosh Chodesh and days of rest. 280 Shabbat and holiday times in four cities were within 75 seconds.

A printed calendar can differ by a few minutes. For religious law, follow your own calendar.
