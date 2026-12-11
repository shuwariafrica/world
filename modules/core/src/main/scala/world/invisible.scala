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

// Unicode 18.0.0's Default_Ignorable_Code_Point, as DerivedCoreProperties.txt derives it from
// PropList.txt and DerivedGeneralCategory.txt: 4174 code points in 17 ranges, the
// characters that show as nothing, which a name may neither begin nor end with; and those of them that may end
// one, closing a sequence (Variation_Selector and U+E007F CANCEL TAG): 261 code points in
// 5 ranges. Each table holds its ranges' first and last code points, in order. Written by the
// build's `invisible` task from the files the pins name; do not edit. Kept as the task writes it, so
// `invisibleCheck` compares it whole past the licence header.
// format: off
private[world] object invisible:
  // The files the table is written from: their Unicode version, and each one's date and sha256.
  val version: String = "18.0.0"
  val propListDate: String = "2026-08-07"
  val propListSha256: String = "f438f532e8737bb8a2702126cdf9c4af5e357c58c7acf9d9eb2fc7c1a1d955d6"
  val categoriesDate: String = "2026-06-29"
  val categoriesSha256: String = "d6b151d2d40ee9b1876d26f417980f45ffae47b6055ccf7203cb31f07a030f94"

  private val ignorableFrom: Array[Int] = Array(
    0xAD, 0x34F, 0x61C, 0x115F, 0x17B4, 0x180B, 0x200B, 0x202A, 0x2060, 0x3164, 0xFE00, 0xFEFF,
    0xFFA0, 0xFFF0, 0x1BCA0, 0x1D173, 0xE0000
  )

  private val ignorableTo: Array[Int] = Array(
    0xAD, 0x34F, 0x61C, 0x1160, 0x17B5, 0x180F, 0x200F, 0x202E, 0x206F, 0x3164, 0xFE0F, 0xFEFF,
    0xFFA0, 0xFFF8, 0x1BCA3, 0x1D17A, 0xE0FFF
  )

  private val closesFrom: Array[Int] = Array(
    0x180B, 0x180F, 0xFE00, 0xE007F, 0xE0100
  )

  private val closesTo: Array[Int] = Array(
    0x180D, 0x180F, 0xFE0F, 0xE007F, 0xE01EF
  )

  // Whether `cp` lies in one of the ranges: a binary search over their first code points.
  private def within(cp: Int, from: Array[Int], to: Array[Int]): Boolean =
    @scala.annotation.tailrec
    def find(lo: Int, hi: Int): Boolean =
      if lo > hi then false
      else
        val mid = (lo + hi) >>> 1
        if cp < from(mid) then find(lo, mid - 1) else if cp > to(mid) then find(mid + 1, hi) else true
    find(0, from.length - 1)

  // A character that shows as nothing.
  def ignorable(cp: Int): Boolean = within(cp, ignorableFrom, ignorableTo)

  // One that may end a name: it closes the sequence before it.
  def closes(cp: Int): Boolean = within(cp, closesFrom, closesTo)
end invisible
