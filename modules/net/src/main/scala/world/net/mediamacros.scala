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

import scala.quoted.*

// The literal reads its constant with the runtime reader while compiling, so the literal and
// `MediaType.parse` cannot disagree.
@scala.annotation.publicInBinary
private[net] object mediaMacros:
  def literal(text: Expr[String])(using Quotes): Expr[MediaType] =
    import quotes.reflect.report
    text.value match
      case None    => report.errorAndAbort("a media type literal takes a constant; text read at run time goes to MediaType.parse")
      case Some(t) =>
        MediaType.parse(t) match
          case Left(e)  => report.errorAndAbort(s"not a media type: ${e.getMessage}")
          case Right(m) => '{ MediaType.trusted(${ Expr(m.value) }) }
