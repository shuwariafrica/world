/****************************************************************************
 * Copyright 2023, 2026 Ali Rashid.                                         *
 *                                                                          *
 * Licensed under the Apache License, Version 2.0 (the "License");          *
 * you may not use this file except in compliance with the License.         *
 * You may obtain a copy of the License at                                  *
 *                                                                          *
 *     http://www.apache.org/licenses/LICENSE-2.0                           *
 *                                                                          *
 * Unless required by applicable law or agreed to in writing, software      *
 * distributed under the License is distributed on an "AS IS" BASIS,        *
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. *
 * See the License for the specific language governing permissions and      *
 * limitations under the License.                                           *
 ****************************************************************************/
package world

// Inputs the time suites share: week conventions as CLDR's supplemental week data records them,
// zones as the IANA time zone database (release 2026c) records them, and TZif files whose every
// byte a test states.
object timeFixtures:

  // First day, minimal days in week one, weekend start and end.
  val britain: Week = Week(Weekday.Monday, 4, Weekday.Saturday, Weekday.Sunday)
  val germany: Week = Week(Weekday.Monday, 4, Weekday.Saturday, Weekday.Sunday)
  val unitedStates: Week = Week(Weekday.Sunday, 1, Weekday.Saturday, Weekday.Sunday)
  val kenya: Week = Week(Weekday.Sunday, 1, Weekday.Saturday, Weekday.Sunday)
  val egypt: Week = Week(Weekday.Saturday, 1, Weekday.Friday, Weekday.Saturday)
  val uganda: Week = Week(Weekday.Monday, 1, Weekday.Sunday, Weekday.Sunday)

  // A consumer's overflow policy: the month's last business day, under a holiday list that runs to the end of 2026.
  object LastBusiness extends Overflow.Total("last business day"):
    private val working = BusinessCalendar(britain, Set.empty, Interval("2026-01-01/2026-12-31"))
    type Refusal = Date.Error.Year | Overflow.Error.Undecided
    def resolve(year: Int, month: Int, day: Int): Either[Refusal, Date] =
      YearMonth
        .of(year, month)
        .map(_.last)
        .left
        .map[Refusal](_ => Date.Error.Year)
        .flatMap
          (working.roll(_, BusinessCalendar.Roll.Preceding).left.map[Refusal] {
            case y: Date.Error.Year                   => y
            case BusinessCalendar.Error.Uncovered(on) => Overflow.Error.Undecided(on)
          })
  end LastBusiness

  // Each zone's rules as `zic -b slim` writes them from tzdata 2026c, in base64 (RFC 9636's own
  // form), as a build compiles its declared zones.
  object zones:
    val utc: Zone = Zone
      (
        "UTC",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAQAAAAAAABVVEMAClVUQzAK")
      )
    val nairobi: Zone = Zone
      (
        "Africa/Nairobi",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAFAAAABAAAABT/////i//R/P////+x7tpY/////7TH4ND/////we2tWP/////MbHrUAQIBAwIAACKEAAAAACMoAAQAACowAAoAACasAA5MTVQAKzAyMzAARUFUACswMjQ1AApFQVQtMwo=")
      )
    val london: Zone = Zone
      (
        "Europe/London",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACfAAAABQAAABH/////Gl0Jy/////+bJq2g/////5vWBSD/////nM8woP////+dpMOg/////56cnaD/////n5caoP////+ghbog/////6F2/KD/////omWcIP////+je8ig/////6ROuKD/////pT/7IP////+mJWAg/////6cnxiD/////qCosIP////+o6/ig/////6oA06D/////qtUVIP////+r6fAg/////6zHbCD/////rcnSIP////+up04g/////6+geaD/////sIcwIP////+xktCg/////7JwTKD/////s3KyoP////+0UC6g/////7VJWiD/////tjAQoP////+3Mnag/////7gP8qD/////uRJYoP////+579Sg/////7rpACD/////u9jxIP////+821cg/////7240yD/////vrH+oP////+/mLUg/////8CbGyD/////wXiXIP/////Cev0g/////8NYeSD/////xFGkoP/////FOFsg/////8Y6wSD/////x1jWoP/////H2gmg/////8oWJpD/////ypdZkP/////L0R6Q/////8x3O5D/////zbEAkP/////OYFgQ/////8+Q4pD/////0G5ekP/////RchYQ/////9H7MhD/////0mn+IP/////TYymg/////9RJ4CD/////1R4hoP/////VQv2Q/////9Xf4BD/////1k6sIP/////W/gOg/////9gujiD/////2PmVIP/////aDnAg/////9rr7CD/////2+UXoP/////cy84g/////93E+aD/////3rTqoP/////frhYg/////+CUzKD/////4XJIoP/////ia3Qg/////+NSKqD/////5FSQoP/////lMgyg/////+Y9rSD/////5xspIP/////oFFSg/////+j7CyD/////6f1xIP/////q2u0g/////+vdUyD/////7LrPIP/////ts/qg/////+6asSD/////74FnoP/////wn30g//////FhSaD/////8n9fIP/////zSmYg//////RfQSD/////9SENoP/////2PyMg//////cA76D/////+B8FIP/////44NGg//////n+5yD/////+sCzoP/////76AOg//////x7q6D//////ce7cAAAAAADcMYgAAAAAAQpWCAAAAAABVCoIAAAAAAGCTogAAAAAAcwiiAAAAAAB+kcIAAAAAAJEGwgAAAAAAnI/iAAAAAACvBOIAAAAAALshqgAAAAAAzQMCAAAAAADZH8oAAAAAAOsBIgAAAAAA9x3qAAAAAAEJkuoAAAAAARUcCgAAAAABJ5EKAAAAAAEzGioAAAAAAUWPKgAAAAABUj65AAAAAAFjjGkAAAAAAXA82QAAAAABgYqJAAAAAAGOOvkAAAAAAZ+IqQAAAAABrDkZAAAAAAG+GnEAAAAAAcrK4QAAAAAB3BiRAAAAAAHoyQEAAAAAAfoWsQAAAAACBschAAAAAAIYFNEAAAAAAiTFQQAAAAACNhLxAAAAAAJCw2EAAAAAAlSkuQAAAAACYMGBAAAAAAJyotkAAAAAAn9TSQAAAAACkKD5AAAAAAKdUWkAAAAAAq6fGQAAAAACu0+JAAAAAALMnTkAAAAAAtlNqQAAAAAC6ptZAAAAAAL3S8kAAAAAAwiZeQAAAAADDnJAACAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQMBAwEDAQMBAwECAQIBAwECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgEEAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgL///+1AAAAAA4QAQQAAAAAAAgAABwgAQwAAA4QAARMTVQAQlNUAEdNVABCRFNUAApHTVQwQlNULE0zLjUuMC8xLE0xMC41LjAK")
      )
    val dublin: Zone = Zone
      (
        "Europe/Dublin",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACRAAAACAAAABT/////V9EK8f////+bJrOR/////5vWCxH/////nM8woP////+dpMOg/////56cnaD/////n5caoP////+ghbog/////6F2/KD/////omWcIP////+je8ig/////6ROuKD/////pT/7IP////+mJWAg/////6cnxiD/////qCosIP////+o6/ig/////6oA06D/////qtUVIP////+r6fAg/////6zHbCD/////rcnSIP////+up04g/////6+geaD/////sIcwIP////+xktCg/////7JwTKD/////s3KyoP////+0UC6g/////7VJWiD/////tjAQoP////+3Mnag/////7gP8qD/////uRJYoP////+579Sg/////7rpACD/////u9jxIP////+821cg/////7240yD/////vrH+oP////+/mLUg/////8CbGyD/////wXiXIP/////Cev0g/////8NYeSD/////xFGkoP/////FOFsg/////8Y6wSD/////x1jWoP/////H2gmg/////9RJ4CD/////1R4hoP/////WTqwg/////9csKCD/////2C6OIP/////Y+ZUg/////9oOcCD/////2uvsIP/////b5Reg/////9zLziD/////3cT5oP/////etOqg/////9+uFiD/////4JTMoP/////hckig/////+JrdCD/////41IqoP/////kVJCg/////+UyDKD/////5j2tIP/////nGykg/////+gUVKD/////6PsLIP/////p/XEg/////+ra7SD/////691TIP/////sus8g/////+2z+qD/////7pqxIP/////vgWeg//////CffSD/////8WFJoP/////yf18g//////NKZiD/////9F9BIP/////1IQ2g//////Y/IyD/////9wDvoP/////4HwUg//////jg0aD/////+f7nIP/////6wLOg//////voA6D//////HuroP/////9x7twAAAAAANwxiAAAAAABClYIAAAAAAFUKggAAAAAAYJOiAAAAAABzCKIAAAAAAH6RwgAAAAAAkQbCAAAAAACcj+IAAAAAAK8E4gAAAAAAuyGqAAAAAADNAwIAAAAAANkfygAAAAAA6wEiAAAAAAD3HeoAAAAAAQmS6gAAAAABFRwKAAAAAAEnkQoAAAAAATMaKgAAAAABRY8qAAAAAAFSPrkAAAAAAWOMaQAAAAABcDzZAAAAAAGBiokAAAAAAY46+QAAAAABn4ipAAAAAAGsORkAAAAAAb4acQAAAAABysrhAAAAAAHcGJEAAAAAAejJAQAAAAAB+haxAAAAAAIGxyEAAAAAAhgU0QAAAAACJMVBAAAAAAI2EvEAAAAAAkLDYQAAAAACVKS5AAAAAAJgwYEAAAAAAnKi2QAAAAACf1NJAAAAAAKQoPkAAAAAAp1RaQAAAAACrp8ZAAAAAAK7T4kAAAAAAsydOQAAAAAC2U2pAAAAAALqm1kAAAAAAvdLyQAAAAADCJl5AAAAAAMV3ZEAECBAMEAwQDBAMEAwQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUEBQQFBAUHBgcGBwYHBgcGBwYHBgcGBwYHBgcGBwYHBgcGBwYHBgcGBwYHBgcGBwYHBgcGBwYHBgf///oPAAD///oPAAQAAAgfAQgAAA4QAQwAAAAAABAAAA4QAQgAAAAAARAAAA4QAAhMTVQARE1UAElTVABCU1QAR01UAApJU1QtMUdNVDAsTTEwLjUuMCxNMy41LjAvMQo=")
      )
    val saoPaulo: Zone = Zone
      (
        "America/Sao_Paulo",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABbAAAAAwAAAAz/////lqpytP////+4D0ng/////7j9QKD/////ufE0MP////+63nQg/////9o4rjD/////2uv6MP/////cGeGw/////9y5WSD/////3fsVMP/////em94g/////9/dmjD/////4FQzIP/////0Wgkw//////UFXiD/////9sBkMP/////3Dh6g//////hRLDD/////+MfFIP/////6CtKw//////qo+KD/////++wGMP/////8i32gAAAAAB3JjjAAAAAAHnjXoAAAAAAfoDWwAAAAACAzz6AAAAAAIYFpMAAAAAAiC8igAAAAACNYELAAAAAAI+JwIAAAAAAlN/KwAAAAACXUxyAAAAAAJyEPMAAAAAAnveOgAAAAACkA8TAAAAAAKZSLIAAAAAAq6g2wAAAAACtrMqAAAAAALMC1MAAAAAAtZsQgAAAAAC6glzAAAAAAL0amIAAAAAAwgHkwAAAAADEdTaAAAAAAMlcgsAAAAAAzBmogAAAAADQ4VDAAAAAANPjBIAAAAAA2IB8wAAAAADbPaKAAAAAAN/bGsAAAAAA4uIUgAAAAADnf4zAAAAAAOo8soAAAAAA7yP+wAAAAADxvDqAAAAAAPcSRMAAAAAA+TvCgAAAAAD+R/jAAAAAAQC7SoAAAAABBhvgwAAAAAEIX7yAAAAAAQ1HCMAAAAABD99EgAAAAAEVNU7AAAAAAReDtoAAAAABHEYYwAAAAAEe3lSAAAAAASPqisAAAAABJl3cgAAAAAErahLAAAAAAS4CToAAAAABMumawAAAAAE1gdaAAAAAATppIsAAAAABPSZIgAAAAAFCDZTAAAAAAUSA5oAAAAABSY0cwAAAAAFMAG6AAAAAAVEMpMAAAAABU6TggAAAAAFYjCzAAAAAAVskaIAAAAABYAu0wAAAAAFio/CAAAAAAWeLPMAAAAABaiN4gAAAAAFveYLAAAAAAXGjAIAIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQIBAgECAQL//9RMAAD//+PgAQT//9XQAAhMTVQALTAyAC0wMwAKPC0wMz4zCg==")
      )
    val santiago: Zone = Zone
      (
        "America/Santiago",
        Zone.Rules
          ("VFppZjMAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjMAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACCAAAABgAAABT/////aYcdxf////+PMEdF/////5tc5VD/////n3zixf////+hAHHA/////7Bed8X/////sXc9QP////+yQQDQ/////7NYcMD/////tCI0UP////+1OaRA/////7YDZ9D/////txrXwP////+35JtQ/////7j9XMD/////uccgUP/////MHG5A/////8xs59D/////09yPwP/////UF9Uw/////9UzVcD/////1XaSQP/////90TxA//////6S+rD//////8zNwAAAAAAActywAAAAAAF1UMAAAAAAAkBJsAAAAAADVTLAAAAAAAQgK7AAAAAABT5PQAAAAAAGAA2wAAAAAAcLvEAAAAAAB9/vsAAAAAAI/hNAAAAAAAm/0bAAAAAACt31QAAAAAALqO4wAAAAAAy910AAAAAADYjQMAAAAAAOnblAAAAAAA9osjAAAAAAEIbVwAAAAAARSJQwAAAAABJmt8AAAAAAEyh2MAAAAAAURpnAAAAAABURkrAAAAAAFiZ7wAAAAAAW8XSwAAAAABgGXcAAAAAAGNFWsAAAAAAZ5j/AAAAAABqxOLAAAAAAG89cQAAAAAAckRqwAAAAAB2vPkAAAAAAHnD8sAAAAAAfjyBAAAAAACB/AzAAAAAAIW8CQAAAAAAiOfswAAAAACNO5EAAAAAAJBndMAAAAAAlOADAAAAAACX5vzAAAAAAJvL4wAAAAAAn2aEwAAAAACj3xMAAAAAAKcK9sAAAAAAq16bAAAAAACuin7AAAAAALLeIwAAAAAAtgoGwAAAAAC6XasAAAAAAL2JjsAAAAAAwgIdAAAAAADFCRbAAAAAAMmBpQAAAAAAzPdcwAAAAADRAS0AAAAAANQtEMAAAAAA2DbhAAAAAADcG1bAAAAAAOAAPQAAAAAA4ywgwAAAAADnpK8AAAAAAOqrqMAAAAAA7yQ3AAAAAADyKzDAAAAAAPajvwAAAAAA+aq4wAAAAAD+I0cAAAAAAQFPKsAAAAABBaLPAAAAAAEIzrLAAAAAAQ0iVwAAAAABEE46wAAAAAEUxskAAAAAARfNwsAAAAABHEZRAAAAAAEfvAjAAAAAASPF2QAAAAABJvG8wAAAAAErRWEAAAAAAS7gAsAAAAABMsTpAAAAAAE3GBzAAAAAATlCCwAAAAABPnK6wAAAAAFBC2cAAAAAAUXyQsAAAAABSK/ZAAAAAAFNccrAAAAAAVAvYQAAAAABXN+YwAAAAAFev7MAAAAAAWRfIMAAAAABZj87AAAAAAFr3qjAAAAAAW2+wwAAAAABcqWewAAAAAF10fMAAAAAAXolJsAAAAABfVF7AAAAAAGBpK7AAAAAAYTRAwAAAAABiSQ2wAAAAAGMdXUAAAAAAZCjvsAECAQMBBAIEAgQCBAIEAgMCAwUEAgMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQMFAwUDBQP//727AAD//727AAT//7mwAAj//8fAAAz//8fAAQz//9XQARBMTVQAU01UAC0wNQAtMDQALTAzAAo8LTA0PjQ8LTAzPixNOS4xLjYvMjQsTTQuMS42LzI0Cg==")
      )
    val lordHowe: Zone = Zone
      (
        "Australia/Lord_Howe",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA4AAAABQAAABn/////cxZ33AAAAAAU/mbgAAAAABY4QPgAAAAAFueKaAAAAAAYIV14AAAAABjHbGgAAAAAGgE/eAAAAAAap05oAAAAABvhIXgAAAAAHIcwaAAAAAAdwQN4AAAAAB55jnAAAAAAH5eq+AAAAAAgWXBwAAAAACGAx3gAAAAAIkKM8AAAAAAjaeP4AAAAACQibvAAAAAAJUnF+AAAAAAl79vwAAAAACcpp/gAAAAAJ8+98AAAAAApCYn4AAAAACmvn/AAAAAAKulr+AAAAAArmLxwAAAAACzSiHgAAAAALXiecAAAAAAusmp4AAAAAC9YgHAAAAAAMJJMeAAAAAAxXUxwAAAAADJyLngAAAAAMz0ucAAAAAA0UhB4AAAAADUdEHAAAAAANjHyeAAAAAA2/PJwAAAAADgbDvgAAAAAONzUcAAAAAA5p+J4AAAAADq8tnAAAAAAO9rS+AAAAAA8pdLwAAAAAD26tPgAAAAAPoW08AAAAAA/mpb4AAAAAEBllvAAAAAAQYOzeAAAAABCRXjwAAAAAENjlXgAAAAARC6VcAAAAABFQ3d4AAAAAEYFPPAAAAAARyNZeAAAAABH95PwAQMCAwIDAgMCAwQDBAMEAwQDBAMEAwQDBAMEAwQDBAMEAwQDBAMEAwQDBAMEAwQDBAMEAwQDBAMAAJUkAAAAAIygAAQAAKG4AQkAAJOoAA8AAJqwARVMTVQAQUVTVAArMTEzMAArMTAzMAArMTEACjwrMTAzMD4tMTA6MzA8KzExPi0xMSxNMTAuMS4wLE00LjEuMAo=")
      )
    val apia: Zone = Zone
      (
        "Pacific/Apia",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAaAAAABwAAABr/////bj3JAP////+RBfwA/////9piBDgAAAAATJ8nsAAAAABNlyvgAAAAAE594mAAAAAATv2LoAAAAABPdw3gAAAAAFBm/uAAAAAAUWAqYAAAAABSRuDgAAAAAFNADGAAAAAAVCbC4AAAAABVH+5gAAAAAFYGpOAAAAAAVv/QYAAAAABX5obgAAAAAFjfsmAAAAAAWcZo4AAAAABav5RgAAAAAFuvhWAAAAAAXKiw4AAAAABdj2dgAAAAAF6IkuAAAAAAX29JYAAAAABgaHTgAQIEAwQDBgUGBQYFBgUGBQYFBgUGBQYFBgUAALCAAAD//18AAAD//15IAAT//3NgAQr//2VQAA4AALbQABIAAMTgARZMTVQALTExMzAALTEwAC0xMQArMTMAKzE0AAo8KzEzPi0xMwo=")
      )
    val kolkata: Zone = Zone
      (
        "Asia/Kolkata",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHAAAABQAAABb/////JroYKP////9D5+sw/////4edvLr/////ytuMKP/////MBXEY/////8yVMqj/////0nQSmAECAwQDBAMAAFLYAAAAAFLQAAQAAEtGAAgAAE1YAAwAAFtoARBMTVQASE1UAE1NVABJU1QAKzA2MzAACklTVC01OjMwCg==")
      )
    val moncton: Zone = Zone
      (
        "America/Moncton",
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACSAAAABgAAABj/////Xh7tvP////+A8bZQ/////564hWD/////n7rdUP////+7PDjQ/////7u0I0D/////vRwa0P////+9lAVA/////777/ND/////v3PnQP/////A297Q/////8FTyUD/////wrvA0P/////DM6tA/////8SbotD/////xRONQP/////GcPjQ/////8cNzUD/////yEjx0P/////I7a9A/////8oWXtD/////ytbLwP/////LiOJg/////9Ij9HD/////0mDt0P/////Tddbg/////9RAz9D/////1VW44P/////WILHQ/////9c1muD/////2ACT0P/////ZFXzg/////9ngddD/////2v6ZYP/////bwFfQ/////9zee2D/////3al0UP/////evl1g/////9+JVlD/////4J4/YP/////haThQ/////+J+IWD/////40kaUP/////kXgNg/////+Uo/FD/////5kcf4P/////nEhjQ/////+gnAeD/////6Rbk0P/////qBuPg/////+r2xtD/////6+bF4P/////s1qjQ/////+3Gp+D/////7r/FUP/////vr8Rg//////Cfp1D/////8Y+mYP/////yf4lQ//////NviGD/////9F9rUP/////1T2pg//////Y/TVD/////9y9MYP/////4KGnQ//////kPLmD/////+ghL0P/////6+Erg//////voLdD//////Ngs4P/////9yA/Q//////64DuD//////6fx0AAAAAAAl/DgAAAAAAGH09AAAAAAAnfS4AAAAAADcPBQAAAAAARg72AAAAAABVDSUAAAAAAIILNgAAAAAAkQllAAAAAACgCVYAAAAAAK8HhQAAAAAAvgd2AAAAAADNmU0AAAAAANwFlgAAAAAA65dtAAAAAAD6l14AAAAAAQmVjQAAAAABGJV+AAAAAAEnk60AAAAAATaTngAAAAABRZHNAAAAAAFUkb4AAAAAAWOP7QAAAAABco/eAAAAAAGCIbUAAAAAAZCN/gAAAAABoB/VAAAAAAGvH8YAAAAAAb4d9QAAAAABzR3mAAAAAAHcHBUAAAAAAescBgAAAAAB+ho1AAAAAAIHXy4AAAAAAhgYVQAAAAACJV1OAAAAAAI2qh0AAAAAAkNbbgAAAAACVKg9AAAAAAJhWY4AAAAAAnKmXQAAAAACf+tWAAAAAAKQpH0AAAAAAp3pdgAAAAACrqKdAAAAAAK75dfAAAAAAs0ypsAAAAAC2eP3wAAAAALrMMbAAAAAAvfiF8AAAAADCS7mwAAAAAMWc9/AAAAAAyctBsAAAAADNHH/wAAAAANFKybAAAAAA1JwH8AAAAADYylGwAAAAANwbj/AAAAAA4G7DsAAAAADjmxfwAAAAAOfuS7AAAAAA6xqf8AAAAADvbdOwAAAAAPK/EfAAAAAA9u1bsAAAAAD6PpnwAAAAAP5s47AAAAABAb4h8AAAAAEGEVWwAAAAAQk9qfAAAAABDZDdsAAAAAEQvTHwAAAAARUQZbAAAAABFmIdAAQMCAwIDAgMCAwIDAgMCAwIDAgMCAwQFAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwIDAgMCAwP//8NEAAD//7mwAAT//9XQAQj//8fAAAz//9XQARD//9XQARRMTVQARVNUAEFEVABBU1QAQVdUAEFQVAAKQVNUNEFEVCxNMy4yLjAsTTExLjEuMAo=")
      )
    val all: Vector[Zone] = Vector(utc, nairobi, london, dublin, saoPaulo, santiago, lordHowe, apia, kolkata, moncton)
  end zones

  // TZif files built byte by byte (RFC 9636 s3), so a reader's branch runs on bytes the test
  // states: a version 1 file, and version 2 files with a chosen body and footer.
  object tzif:
    def be(v: Int): Vector[Byte] = Vector((v >>> 24).toByte, (v >>> 16).toByte, (v >>> 8).toByte, v.toByte)
    def be(v: Long): Vector[Byte] = be((v >>> 32).toInt) ++ be(v.toInt)

    def header(version: Byte, timecnt: Int, typecnt: Int): Vector[Byte] = header(version, Vector(0, 0, 0, timecnt, typecnt, 1))

    // A header with all six counts in the wire's order: isutcnt, isstdcnt, leapcnt, timecnt, typecnt, charcnt.
    def header(version: Byte, counts: Vector[Int]): Vector[Byte] =
      Vector[Byte]('T', 'Z', 'i', 'f', version) ++ Vector.fill[Byte](15)(0) ++ counts.flatMap(be)

    def types(offsets: Vector[Int]): Vector[Byte] = offsets.flatMap(o => be(o) ++ Vector[Byte](0, 0))

    def v1(times: Vector[Int], indices: Vector[Byte], offsets: Vector[Int]): Array[Byte] =
      (header(0.toByte, times.size, offsets.size) ++ times.flatMap(be) ++ indices ++ types(offsets) ++ Vector[Byte](0)).toArray

    def v2(times: Vector[Long], indices: Vector[Byte], offsets: Vector[Int], footer: String): Array[Byte] =
      (header('2'.toByte, 0, 1) ++ types(offsets.take(1)) ++ Vector[Byte](0)
        ++ header('2'.toByte, times.size, offsets.size) ++ times.flatMap(be) ++ indices ++ types(offsets) ++ Vector[Byte](0)
        ++ Vector[Byte]('\n') ++ footer.getBytes("US-ASCII").toVector ++ Vector[Byte]('\n')).toArray
  end tzif
end timeFixtures
