package com.precipite.spectra.dashboard

import com.precipite.spectra.app.Navigator
import com.precipite.spectra.app.Routes

/** Settings' pages the dashboard opens: Tor's, from its indicator, and the endpoint catalog, from a notice. */
internal fun Navigator.openTorSettings() = push(Routes.TorSettings)

internal fun Navigator.openEndpointSettings() = push(Routes.EndpointSettings)
