package com.kuro.lite.feature.guard.domain

object InstalledAppsSnapshotPolicy {
    val youtubePackages = setOf(
        "com.google.android.youtube",
        "com.google.android.apps.youtube.kids",
        "com.google.android.apps.youtube.music"
    )

    val foodDeliveryPackages = setOf(
        "com.glovo",
        "com.bolt.deliveryclient",
        "com.wolt.android",
        "com.ubercab.eats",
        "com.dd.doordash",
        "com.deliveroo.orderapp",
        "com.justeat.app.uk",
        "nl.postcode.app",
        "com.takeaway.android",
        "com.grubhub.android",
        "com.global.foodpanda.android",
        "com.postmates.android",
        "com.instacart.client",
        "ua.silpo.app",
        "ua.zakaz.app",
        "dominos.ua",
        "ua.mistercat.app",
        "ua.mafia.app"
    )

    val adultAndNsfwGatewayPackages = setOf(
        // Reddit & third-party Reddit clients
        "com.reddit.frontpage",
        "com.rubenmayayo.reddit",
        "ml.docilealligator.infinityforreddit",
        "com.andrewshu.android.reddit",
        "com.laurencedawson.reddit_sync",
        "free.reddit.news",
        "com.onelouder.baconreader",
        // Social softcore & short-video gateways
        "com.twitter.android",
        "com.twitter.android.lite",
        "com.instagram.android",
        "com.instagram.lite",
        "com.instagram.barcelona",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically.go",
        "com.snapchat.android",
        "com.tumblr",
        "com.pinterest",
        "com.vkontakte.android",
        "com.ninegag.android.app",
        "com.deviantart.android.damobile",
        // Live-cam, video-chat roulette & dating
        "tv.twitch.android.app",
        "com.kick.mobile",
        "sg.bigo.live",
        "com.sgiggle.production",
        "videochat.ometv",
        "com.azarlive.android",
        "com.omegle.android",
        "com.tinder",
        "com.bumble.app",
        "com.badoo.mobile",
        "co.hinge.app",
        "com.grindrapp.android",
        "com.pure.app",
        "co.feeld",
        // NSFW AI companions & generators
        "ai.character.app",
        "com.chai.app",
        "ai.replika.app",
        "com.socialquantum.talkie",
        "com.polyai.android",
        "ai.dopple.app",
        "com.crushon.ai",
        "ai.spicychat.app",
        "com.janitorai.app",
        "com.civitai.app",
        // Adult manga, imageboards & adult apps
        "jp.pxv.android",
        "eu.kanade.tachiyomi",
        "app.mihon",
        "xyz.jmir.tachiyomi.mi",
        "com.chaturbate.app",
        "com.onlyfans.app",
        "com.imgur.mobile",
        "com.github.adamantcheese.chan",
        "com.github.k1rakishou.chan",
        // Third-party & Tor/proxy browsers (locked even during Emergency)
        "org.torproject.torbrowser",
        "org.torproject.android",
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "org.mozilla.focus",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.duckduckgo.mobile.android",
        "com.microsoft.emmx",
        "com.vivaldi.browser",
        "com.UCMobile.intl",
        "com.kiwibrowser.browser",
        "com.aloha.browser",
        "com.alohamobile.browser",
        "mark.via.gp",
        "org.cromite.cromite",
        "app.vanadium.browser",
        // Samsung Secure Folder (hidden second-profile bypass)
        "com.samsung.knox.securefolder"
    )

    val blockedGamePackages = setOf(
        "com.nekki.shadowfight",
        "com.nekki.shadowfight2",
        "com.nekki.shadowfight3",
        "com.nekki.shadowfight.shades"
    )

    /** Packages that must never be allowed, regardless of snapshot or allowlist. */
    val alwaysBlockedPackages: Set<String>
        get() = youtubePackages + foodDeliveryPackages + adultAndNsfwGatewayPackages + blockedGamePackages

    fun browserPackages(
        declaredBrowserPackages: Set<String>,
        launchablePackages: Set<String>,
        genericWebHandlerPackages: Set<String>
    ): Set<String> = declaredBrowserPackages + (launchablePackages intersect genericWebHandlerPackages)

    fun basePackages(
        installedPackages: Set<String>,
        browserPackages: Set<String>,
        ownPackageName: String
    ): Set<String> =
        (installedPackages - browserPackages - youtubePackages - foodDeliveryPackages - adultAndNsfwGatewayPackages - blockedGamePackages) + ownPackageName
}
