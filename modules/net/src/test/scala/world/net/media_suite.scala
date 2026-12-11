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
package world.net

import scala.compiletime.testing.typeCheckErrors

import munit.FunSuite

class MediaTypeSuite extends FunSuite:

  test("RFC 9110's equivalent spellings of a Content-Type are one value, the preferred form its text"):
    Vector("text/html;charset=utf-8", "Text/HTML;Charset=\"utf-8\"", "text/html; charset=\"utf-8\"", "text/html;charset=UTF-8")
      .foreach(text => assertEquals(MediaType.parse(text).map(_.value), Right("text/html;charset=utf-8"), text))

  test("parameters are held by name, a non-token value quoted, and every value reads back"):
    assertEquals(MediaType.parse("application/x; b=2; a=\"one two\"").map(_.value), Right("application/x;a=\"one two\";b=2"))
    assertEquals
      (
        MediaType.parse("application/x;a=\"say \\\"hi\\\"\"").flatMap(t => MediaType.parse(t.value)).map(_.parameter("A")),
        Right(Some("say \"hi\""))
      )
    assertEquals(MediaType.parse("multipart/form-data; boundary=AbC").map(_.parameter("boundary")), Right(Some("AbC")))

  test("an Accept range, a duplicate parameter, space around = and an unterminated quote are refused at their place"):
    assertEquals(MediaType.parse("*/*"), Left(MediaType.Error.Range))
    assertEquals(MediaType.parse("text/*"), Left(MediaType.Error.Range))
    assertEquals(MediaType.parse("text/plain;a=1;A=2"), Left(MediaType.Error.Duplicate(15)))
    assertEquals(MediaType.parse("text/plain;a = 1"), Left(MediaType.Error.Form(12)))
    assertEquals(MediaType.parse("text/plain;a=\"x"), Left(MediaType.Error.Unterminated(13)))
    assertEquals(MediaType.parse("text"), Left(MediaType.Error.Form(4)))

  test("a quoted value refuses a control character, escaped or not, so no header line can be injected"):
    assertEquals(MediaType.parse("text/plain;x=\"a\r\nSet-Cookie: s=1\""), Left(MediaType.Error.Form(15)))
    assertEquals(MediaType.parse("text/plain;x=\"a\\\u0000b\""), Left(MediaType.Error.Form(16)))
    assertEquals(MediaType.parse("text/plain;x=\"a\u007fb\""), Left(MediaType.Error.Form(15)))
    assertEquals(MediaType.parse("text/plain;x=\"a\tb\"").map(_.parameter("x")), Right(Some("a\tb")))

  test("the structured suffix and the essence a dispatch on format reads"):
    assertEquals(MediaType.ProblemJSON.suffix, Some("json"))
    assertEquals(MediaType.SVG.suffix, Some("xml"))
    assertEquals(MediaType.JSON.suffix, None)
    assertEquals(MediaType.parse("text/html;charset=utf-8").map(_.essence), Right(MediaType.HTML))

  test("the sixteen registered constants are their types and read back as themselves"):
    val registered = Vector
      (
        MediaType.JSON -> "application/json",
        MediaType.ProblemJSON -> "application/problem+json",
        MediaType.Text -> "text/plain",
        MediaType.HTML -> "text/html",
        MediaType.CSS -> "text/css",
        MediaType.CSV -> "text/csv",
        MediaType.JavaScript -> "text/javascript",
        MediaType.XML -> "application/xml",
        MediaType.FormURLEncoded -> "application/x-www-form-urlencoded",
        MediaType.FormData -> "multipart/form-data",
        MediaType.Octets -> "application/octet-stream",
        MediaType.MessagePack -> "application/vnd.msgpack",
        MediaType.PDF -> "application/pdf",
        MediaType.PNG -> "image/png",
        MediaType.JPEG -> "image/jpeg",
        MediaType.SVG -> "image/svg+xml"
      )
    registered.foreach { (c, text) =>
      assertEquals(c.value, text)
      assertEquals(MediaType.parse(text), Right(c))
    }

  test("an unregistered type a server sends is a literal, read while compiling"):
    assertEquals(MediaType("text/event-stream").value, "text/event-stream")
    assertEquals(MediaType("Text/Plain; Charset=UTF-8"), MediaType.parse("text/plain;charset=utf-8").fold(e => fail(e.toString), identity))

  test("a literal refuses a range or a malformed type while compiling, and sends run-time text to parse"):
    assertEquals(typeCheckErrors("world.net.MediaType(\"text/event-stream\")"), Nil)
    assertEquals
      (
        typeCheckErrors("world.net.MediaType(\"*/*\")").map(_.message),
        List("not a media type: a media range, not a media type")
      )
    assertEquals
      (
        typeCheckErrors("world.net.MediaType(\"text\")").map(_.message),
        List("not a media type: not type/subtype with name=value parameters")
      )
    assertEquals
      (
        typeCheckErrors("{ val t = \"text/plain\"; world.net.MediaType(t) }").map(_.message),
        List("a media type literal takes a constant; text read at run time goes to MediaType.parse")
      )
end MediaTypeSuite
