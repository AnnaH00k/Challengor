package tech.hookin.challengor.ui.utils

/** True in the browser build, where "share" and "add to calendar" become file downloads, so labels say so. */
expect val isWebPlatform: Boolean

/** True on desktop and in the browser, where a big window makes room for the one-page dashboard. */
expect val isDesktopOrWeb: Boolean
