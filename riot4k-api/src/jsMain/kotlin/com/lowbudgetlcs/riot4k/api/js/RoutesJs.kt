package com.lowbudgetlcs.riot4k.api.js

import com.lowbudgetlcs.riot4k.core.routes.PlatformRoute
import com.lowbudgetlcs.riot4k.core.routes.RegionalRoute
import com.lowbudgetlcs.riot4k.core.routes.ValPlatformRoute

internal fun regionalRoute(value: String): RegionalRoute = RegionalRoute.valueOf(value.uppercase())

internal fun platformRoute(value: String): PlatformRoute = PlatformRoute.valueOf(value.uppercase())

internal fun valPlatformRoute(value: String): ValPlatformRoute = ValPlatformRoute.valueOf(value.uppercase())
