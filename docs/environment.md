# Environment: sky, sun, moon, weather

The widget stage draws a quiet sky behind Mochi. It can be turned off with "Show environment".

| Layer | Source | Without data |
|---|---|---|
| Sun position, sunrise, sunset | NOAA solar algorithm (`Solar`), tested against published tables for London, Sydney and Tromsø (polar day and night) | Sky colour follows the clock; no sun is drawn |
| Moon phase (8) and illumination | Meeus lunar terms (`Lunar`), tested against USNO phase dates for January 2024 | Phase is known, but no moon is drawn without a location |
| Moon visibility | Moon altitude at the location; drawn only above the horizon; lit side mirrored in the southern hemisphere | Not drawn |
| Weather | Open-Meteo current `weather_code` and wind, refreshed at most hourly and shown for 3 hours | Unknown: calm sky, no weather states |

## Location

Choose one under Settings → Sky location:
- **Off** (default): no location is used.
- **Approximate**: Android's coarse location. The app asks for `ACCESS_COARSE_LOCATION` only when you pick this mode. If you deny it, everything keeps working with the clock sky.
- **Manual**: type a latitude and longitude.
- **IP estimate**: ipapi.co estimates your area from your IP address. Earlier versions' "Use local sky" setting carries over as this mode.

Every point is rounded to 0.1° (about 11 km) before it is stored or sent. Klaude never asks for fine location. The rounded point goes only to Open-Meteo, with no key and no account.

The theme (light or dark) is never chosen from the time of day. Only the sky reflects the time.
