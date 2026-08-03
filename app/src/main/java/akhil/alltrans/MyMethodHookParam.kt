/*
 * Copyright 2024 Akhil Kedia
 * This file is part of AllTrans.
 */

package akhil.alltrans

import java.lang.reflect.Member

class MyMethodHookParam(
    @JvmField var method: Member,
    @JvmField var thisObject: Any?,
    @JvmField var args: Array<Any?>
)
