/*
 * Copyright 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package androidx.media3.exoplayer.audio;

import androidx.annotation.IntDef;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** The layout constants accepted by Ember's page-aligned IAMF Tools JNI adapter. */
public final class IamfUtil {
  public static final long REQUESTED_MIX_PRESENTATION_ID_UNSET = -1;
  public static final int OUTPUT_LAYOUT_UNSET = -1;
  public static final int OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_A_0_2_0 = 0;
  public static final int OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_B_0_5_0 = 1;
  public static final int OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_I_0_7_0 = 8;
  public static final int OUTPUT_LAYOUT_BINAURAL = 14;

  @IntDef({
    OUTPUT_LAYOUT_UNSET,
    OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_A_0_2_0,
    OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_B_0_5_0,
    OUTPUT_LAYOUT_ITU2051_SOUND_SYSTEM_I_0_7_0,
    OUTPUT_LAYOUT_BINAURAL
  })
  @Retention(RetentionPolicy.SOURCE)
  public @interface OutputLayout {}

  private IamfUtil() {}
}
