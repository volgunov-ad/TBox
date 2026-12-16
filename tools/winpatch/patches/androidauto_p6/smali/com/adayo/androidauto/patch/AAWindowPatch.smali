.class public final Lcom/adayo/androidauto/patch/AAWindowPatch;
.super Ljava/lang/Object;
.source "AAWindowPatch.java"


# static fields
.field private static final ACC_OFF:Ljava/lang/String; = "com.device.accoff"

.field private static final ACC_ON:Ljava/lang/String; = "com.device.accon"

.field private static final BARS_HEIGHT:I = 0x360

.field private static final BARS_HEIGHT_MM:I = 0x80

.field private static final BARS_WIDTH:I = 0x780

.field private static final BARS_WIDTH_MM:I = 0x11d

.field private static final CONNECT_STATUS:Ljava/lang/String; = "com.adayo.androidauto.action.NOTIFY_ANDROID_AUTO_CONNECT_STATUS"

.field private static final DISPLAY_REDIRECT_DEBOUNCE_MS:J = 0x258L

.field static final LAYOUT_KEY:Ljava/lang/String; = "tbox_winpatch_layout"

.field private static final LAYOUT_SWITCH_WINDOW_MS:J = 0x2ee0L

.field private static final POWER_OFF:Ljava/lang/String; = "com.device.poweroff"

.field private static final POWER_ON:Ljava/lang/String; = "com.device.poweron"

.field private static final REDIRECTED:Ljava/lang/String; = "com.adayo.androidauto.patch.REDIRECTED"

.field private static final SUPPRESS_MS:J = 0xbb8L

.field private static final WINDOW_HEIGHT:I = 0x361

.field private static final WINDOW_HEIGHT_MM:I = 0x80

.field private static final WINDOW_WIDTH:I = 0x52f

.field private static final WINDOW_WIDTH_MM:I = 0xc5

.field private static volatile accWatchReady:Z

.field private static volatile activeDisplayId:I

.field private static volatile activityVisible:Z

.field private static current:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Landroid/app/Activity;",
            ">;"
        }
    .end annotation
.end field

.field private static volatile lastDisplayRedirectAtMs:J

.field private static volatile lastDisplayRedirectTarget:I

.field private static volatile layoutSwitchUntilMs:J

.field private static receiverRegistered:Z

.field private static volatile suppressUntilMs:J


# direct methods
.method static constructor <clinit>()V
    .locals 2

    .line 29
    new-instance v0, Ljava/lang/ref/WeakReference;

    const/4 v1, 0x0

    invoke-direct {v0, v1}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    .line 83
    const/4 v0, -0x1

    sput v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectTarget:I

    .line 86
    sput v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activeDisplayId:I

    return-void
.end method

.method public constructor <init>()V
    .locals 0

    .line 28
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method static synthetic access$000()Z
    .locals 1

    .line 28
    sget-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->accWatchReady:Z

    return v0
.end method

.method static synthetic access$002(Z)Z
    .locals 0

    .line 28
    sput-boolean p0, Lcom/adayo/androidauto/patch/AAWindowPatch;->accWatchReady:Z

    return p0
.end method

.method static synthetic access$100()V
    .locals 0

    .line 28
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->allowUi()V

    return-void
.end method

.method static synthetic access$200()V
    .locals 0

    .line 28
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressForGrace()V

    return-void
.end method

.method static synthetic access$300(Landroid/content/Context;)V
    .locals 0

    .line 28
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->releaseUi(Landroid/content/Context;)V

    return-void
.end method

.method private static allowUi()V
    .locals 2

    .line 134
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressUntilMs:J

    .line 135
    return-void
.end method

.method private static alreadyRedirected(Landroid/app/Activity;)Z
    .locals 2

    .line 292
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    .line 293
    const/4 v0, 0x0

    if-eqz p0, :cond_0

    const-string v1, "com.adayo.androidauto.patch.REDIRECTED"

    invoke-virtual {p0, v1, v0}, Landroid/content/Intent;->getBooleanExtra(Ljava/lang/String;Z)Z

    move-result p0

    if-eqz p0, :cond_0

    const/4 v0, 0x1

    :cond_0
    return v0
.end method

.method public static applyViewport(Landroid/view/SurfaceView;Landroid/graphics/Rect;)V
    .locals 4

    .line 507
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object v0

    check-cast v0, Landroid/view/ViewGroup;

    .line 508
    const/4 v1, 0x1

    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setClipChildren(Z)V

    .line 509
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setClipToPadding(Z)V

    .line 510
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v1

    check-cast v1, Landroid/view/ViewGroup$MarginLayoutParams;

    .line 511
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getWidth()I

    move-result v2

    .line 512
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getHeight()I

    move-result v0

    .line 513
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->width:I

    .line 514
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->height:I

    .line 515
    iget v3, p1, Landroid/graphics/Rect;->left:I

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I

    .line 516
    iget v3, p1, Landroid/graphics/Rect;->top:I

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I

    .line 517
    iget v3, p1, Landroid/graphics/Rect;->right:I

    sub-int v3, v2, v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->rightMargin:I

    .line 518
    iget v3, p1, Landroid/graphics/Rect;->bottom:I

    sub-int v3, v0, v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    .line 519
    invoke-virtual {p0, v1}, Landroid/view/SurfaceView;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    .line 520
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "applyViewport parent="

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v2, "x"

    invoke-virtual {p0, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, " viewport="

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, " margins="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    iget p1, v1, Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, ","

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    iget v0, v1, Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    iget v0, v1, Landroid/view/ViewGroup$MarginLayoutParams;->rightMargin:I

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    iget p1, v1, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    const-string p1, "AAWindowPatch"

    invoke-static {p1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 523
    return-void
.end method

.method public static barsMode(Landroid/content/Context;)Z
    .locals 2

    .line 230
    :try_start_0
    const-string v0, "bars"

    invoke-virtual {p0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;

    move-result-object p0

    const-string v1, "tbox_winpatch_layout"

    invoke-static {p0, v1}, Landroid/provider/Settings$Global;->getString(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;

    move-result-object p0

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    return p0

    .line 231
    :catch_0
    move-exception p0

    .line 232
    const-string v0, "AAWindowPatch"

    const-string v1, "layout read failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 233
    const/4 p0, 0x0

    return p0
.end method

.method public static clearLayoutSwitching()V
    .locals 4

    .line 127
    sget-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->layoutSwitchUntilMs:J

    const-wide/16 v2, 0x0

    cmp-long v0, v0, v2

    if-eqz v0, :cond_0

    .line 128
    sput-wide v2, Lcom/adayo/androidauto/patch/AAWindowPatch;->layoutSwitchUntilMs:J

    .line 129
    const-string v0, "AAWindowPatch"

    const-string v1, "layout switch settled"

    invoke-static {v0, v1}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 131
    :cond_0
    return-void
.end method

.method public static ensureWindow(Landroid/app/Activity;)V
    .locals 4

    .line 377
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 378
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    if-eqz v0, :cond_1

    .line 379
    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-nez v0, :cond_0

    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 380
    :cond_0
    return-void

    .line 382
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 383
    new-instance v1, Ljava/lang/StringBuilder;

    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v2, "activity display="

    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v1

    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v1

    const-string v2, " bars="

    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v1

    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v2

    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Z)Ljava/lang/StringBuilder;

    move-result-object v1

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v1

    const-string v2, "AAWindowPatch"

    invoke-static {v2, v1}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 384
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v1

    if-eqz v1, :cond_5

    .line 385
    if-nez v0, :cond_2

    .line 386
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->keepBars(Landroid/app/Activity;)V

    .line 387
    return-void

    .line 389
    :cond_2
    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-nez v0, :cond_4

    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_3

    goto :goto_1

    .line 394
    :cond_3
    :try_start_0
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 395
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v0

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    const/4 v1, 0x0

    invoke-static {v0, p0, v1, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 398
    goto :goto_0

    .line 396
    :catch_0
    move-exception p0

    .line 397
    const-string v0, "bars redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 399
    :goto_0
    return-void

    .line 390
    :cond_4
    :goto_1
    const-string p0, "bars redirect did not reach the main display"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 391
    return-void

    .line 401
    :cond_5
    if-nez v0, :cond_9

    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-eqz v0, :cond_6

    goto :goto_3

    .line 402
    :cond_6
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_7

    .line 403
    const-string p0, "redirect did not reach window; refusing retry"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 404
    return-void

    .line 406
    :cond_7
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v0

    .line 407
    if-gez v0, :cond_8

    .line 408
    const-string p0, "launcher window unavailable; refusing redirect"

    invoke-static {v2, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 409
    return-void

    .line 412
    :cond_8
    :try_start_1
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 413
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v1

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    const/4 v3, 0x1

    invoke-static {v1, p0, v0, v3}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 416
    goto :goto_2

    .line 414
    :catch_1
    move-exception p0

    .line 415
    const-string v0, "window redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 417
    :goto_2
    return-void

    .line 401
    :cond_9
    :goto_3
    return-void
.end method

.method public static interceptOnCreate(Landroid/app/Activity;)Z
    .locals 11

    .line 297
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 298
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    const/4 v1, 0x1

    const-string v2, "AAWindowPatch"

    if-eqz v0, :cond_0

    .line 299
    const-string v0, "interceptOnCreate suppressed, acc off"

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 300
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 301
    return v1

    .line 303
    :cond_0
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->notifyLauncherConnected(Landroid/content/Context;)V

    .line 304
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 305
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v3

    const/4 v4, 0x0

    if-eqz v3, :cond_3

    .line 306
    if-nez v0, :cond_1

    .line 307
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->keepBars(Landroid/app/Activity;)V

    .line 308
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 309
    return v4

    .line 311
    :cond_1
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v3

    if-eqz v3, :cond_2

    .line 312
    const-string v0, "interceptOnCreate: bars redirect did not reach the main display"

    invoke-static {v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 313
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 314
    return v4

    .line 317
    :cond_2
    :try_start_0
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 318
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v3

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object v5

    invoke-static {v3, v5, v4, v4}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 319
    new-instance v3, Ljava/lang/StringBuilder;

    invoke-direct {v3}, Ljava/lang/StringBuilder;-><init>()V

    const-string v5, "interceptOnCreate display="

    invoke-virtual {v3, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v3

    invoke-virtual {v3, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v0

    const-string v3, " -> main"

    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 320
    return v1

    .line 321
    :catch_0
    move-exception v0

    .line 322
    const-string v1, "interceptOnCreate bars redirect failed"

    invoke-static {v2, v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 323
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 324
    return v4

    .line 327
    :cond_3
    if-lez v0, :cond_5

    .line 328
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectAtMs:J

    .line 329
    const/4 v0, -0x1

    sput v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectTarget:I

    .line 330
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 331
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->isLayoutSwitching()Z

    move-result p0

    if-eqz p0, :cond_4

    .line 332
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->clearLayoutSwitching()V

    .line 334
    :cond_4
    return v4

    .line 336
    :cond_5
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object v0

    .line 337
    if-eqz v0, :cond_6

    const-string v3, "com.adayo.androidauto.patch.REDIRECTED"

    invoke-virtual {v0, v3, v4}, Landroid/content/Intent;->getBooleanExtra(Ljava/lang/String;Z)Z

    move-result v3

    if-eqz v3, :cond_6

    .line 338
    const-string v0, "interceptOnCreate: redirect did not reach window; refusing retry"

    invoke-static {v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 339
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 340
    return v4

    .line 342
    :cond_6
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v3

    .line 343
    if-gtz v3, :cond_7

    .line 344
    const-string v0, "interceptOnCreate: launcher window unavailable; allowing display=0"

    invoke-static {v2, v0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 345
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 346
    return v4

    .line 348
    :cond_7
    sget-object v5, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v5}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v5

    check-cast v5, Landroid/app/Activity;

    .line 349
    if-eqz v5, :cond_8

    invoke-virtual {v5}, Landroid/app/Activity;->isFinishing()Z

    move-result v5

    if-nez v5, :cond_8

    sget-boolean v5, Lcom/adayo/androidauto/patch/AAWindowPatch;->activityVisible:Z

    if-eqz v5, :cond_8

    sget v5, Lcom/adayo/androidauto/patch/AAWindowPatch;->activeDisplayId:I

    if-ne v5, v3, :cond_8

    .line 351
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 352
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v0, "interceptOnCreate: already visible on display="

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, ", absorbing"

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v2, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 353
    return v1

    .line 355
    :cond_8
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v5

    .line 356
    sget v7, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectTarget:I

    if-ne v7, v3, :cond_9

    sget-wide v7, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectAtMs:J

    sub-long v7, v5, v7

    const-wide/16 v9, 0x258

    cmp-long v7, v7, v9

    if-gez v7, :cond_9

    .line 358
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 359
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v0, "interceptOnCreate: redirect to display="

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, " in flight, absorbing"

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v2, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 360
    return v1

    .line 363
    :cond_9
    :try_start_1
    sput-wide v5, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectAtMs:J

    .line 364
    sput v3, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectTarget:I

    .line 365
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 366
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v5

    invoke-static {v5, v0, v3, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 367
    new-instance v0, Ljava/lang/StringBuilder;

    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v5, "interceptOnCreate display=0 -> display="

    invoke-virtual {v0, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 368
    return v1

    .line 369
    :catch_1
    move-exception v0

    .line 370
    const-string v1, "interceptOnCreate redirect failed"

    invoke-static {v2, v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 371
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 372
    return v4
.end method

.method public static isLayoutSwitching()Z
    .locals 4

    .line 116
    sget-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->layoutSwitchUntilMs:J

    .line 117
    const-wide/16 v2, 0x0

    cmp-long v2, v0, v2

    if-lez v2, :cond_0

    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v2

    cmp-long v0, v2, v0

    if-gez v0, :cond_0

    const/4 v0, 0x1

    goto :goto_0

    :cond_0
    const/4 v0, 0x0

    :goto_0
    return v0
.end method

.method public static isVideoKeyframe([B)Z
    .locals 6

    .line 101
    const/4 v0, 0x0

    if-eqz p0, :cond_4

    array-length v1, p0

    const/4 v2, 0x4

    if-ge v1, v2, :cond_0

    goto :goto_1

    .line 102
    :cond_0
    array-length v1, p0

    add-int/lit8 v1, v1, -0x3

    const/16 v2, 0x40

    invoke-static {v1, v2}, Ljava/lang/Math;->min(II)I

    move-result v1

    .line 103
    move v2, v0

    :goto_0
    if-ge v2, v1, :cond_3

    .line 104
    aget-byte v3, p0, v2

    if-nez v3, :cond_2

    add-int/lit8 v3, v2, 0x1

    aget-byte v3, p0, v3

    if-nez v3, :cond_2

    add-int/lit8 v3, v2, 0x2

    aget-byte v3, p0, v3

    const/4 v4, 0x1

    if-ne v3, v4, :cond_2

    .line 105
    add-int/lit8 v3, v2, 0x3

    aget-byte v3, p0, v3

    and-int/lit8 v3, v3, 0x1f

    .line 106
    const/4 v5, 0x7

    if-eq v3, v5, :cond_1

    const/16 v5, 0x8

    if-eq v3, v5, :cond_1

    const/4 v5, 0x5

    if-ne v3, v5, :cond_2

    .line 107
    :cond_1
    return v4

    .line 103
    :cond_2
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    .line 111
    :cond_3
    return v0

    .line 101
    :cond_4
    :goto_1
    return v0
.end method

.method public static keepBars(Landroid/app/Activity;)V
    .locals 1

    .line 255
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-nez v0, :cond_0

    return-void

    .line 256
    :cond_0
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    if-eqz v0, :cond_1

    return-void

    .line 257
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;

    move-result-object p0

    .line 258
    const/16 v0, 0x600

    invoke-virtual {p0, v0}, Landroid/view/Window;->clearFlags(I)V

    .line 260
    const v0, -0x7ffff800

    invoke-virtual {p0, v0}, Landroid/view/Window;->addFlags(I)V

    .line 262
    invoke-virtual {p0}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object p0

    const/4 v0, 0x0

    invoke-virtual {p0, v0}, Landroid/view/View;->setSystemUiVisibility(I)V

    .line 263
    const-string p0, "AAWindowPatch"

    const-string v0, "keepBars"

    invoke-static {p0, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 264
    return-void
.end method

.method public static markLayoutSwitching()V
    .locals 4

    .line 122
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    const-wide/16 v2, 0x2ee0

    add-long/2addr v0, v2

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->layoutSwitchUntilMs:J

    .line 123
    return-void
.end method

.method public static notifyLauncherConnected(Landroid/content/Context;)V
    .locals 4

    .line 201
    const-string v0, "AAWindowPatch"

    new-instance v1, Landroid/content/Intent;

    const-string v2, "com.adayo.androidauto.action.NOTIFY_ANDROID_AUTO_CONNECT_STATUS"

    invoke-direct {v1, v2}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 202
    const-string v2, "connect_status"

    const/4 v3, 0x1

    invoke-virtual {v1, v2, v3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 203
    const-string v2, "connectStatus"

    invoke-virtual {v1, v2, v3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 205
    :try_start_0
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {p0, v1}, Landroid/content/Context;->sendBroadcast(Landroid/content/Intent;)V

    .line 206
    const-string p0, "launcher icon connected"

    invoke-static {v0, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 209
    goto :goto_0

    .line 207
    :catch_0
    move-exception p0

    .line 208
    const-string v1, "launcher icon notify failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 210
    :goto_0
    return-void
.end method

.method private static releaseUi(Landroid/content/Context;)V
    .locals 2

    .line 213
    sget-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 214
    if-eqz v0, :cond_0

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_0

    .line 215
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 217
    :cond_0
    new-instance v0, Landroid/content/Intent;

    const-string v1, "android.intent.action.MAIN"

    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 218
    const-string v1, "android.intent.category.HOME"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addCategory(Ljava/lang/String;)Landroid/content/Intent;

    .line 219
    const-string v1, "com.adayo.launcher"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 220
    const/high16 v1, 0x10000000

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 222
    :try_start_0
    invoke-virtual {p0, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 225
    goto :goto_0

    .line 223
    :catch_0
    move-exception p0

    .line 224
    const-string v0, "AAWindowPatch"

    const-string v1, "home after acc off failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 226
    :goto_0
    return-void
.end method

.method public static start(Landroid/content/Context;Landroid/content/Intent;)V
    .locals 4

    .line 420
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 421
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    const-string v1, "AAWindowPatch"

    if-eqz v0, :cond_0

    .line 422
    const-string p0, "start suppressed, acc off"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 423
    return-void

    .line 425
    :cond_0
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-eqz v0, :cond_2

    .line 426
    sget-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 427
    if-eqz v0, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_1

    .line 428
    invoke-virtual {v0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v1

    invoke-interface {v1}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v1

    invoke-virtual {v1}, Landroid/view/Display;->getDisplayId()I

    move-result v1

    .line 429
    if-eqz v1, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 431
    :cond_1
    const/4 v0, 0x0

    invoke-static {p0, p1, v0, v0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 432
    return-void

    .line 434
    :cond_2
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v0

    .line 435
    sget-object v2, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v2}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Landroid/app/Activity;

    .line 436
    if-eqz v2, :cond_5

    invoke-virtual {v2}, Landroid/app/Activity;->isFinishing()Z

    move-result v3

    if-nez v3, :cond_5

    .line 437
    invoke-virtual {v2}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v3

    invoke-interface {v3}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v3

    invoke-virtual {v3}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    .line 438
    if-lez v3, :cond_4

    if-ne v3, v0, :cond_4

    .line 439
    sget-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activityVisible:Z

    if-eqz v0, :cond_3

    sget v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activeDisplayId:I

    if-ne v0, v3, :cond_3

    .line 440
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "start: already visible on display="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, ", absorbing"

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 441
    return-void

    .line 443
    :cond_3
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object v0

    .line 444
    invoke-virtual {v0, v3}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 445
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {v0}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object v0

    invoke-virtual {p0, p1, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 446
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "start existing window display="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 447
    return-void

    .line 449
    :cond_4
    invoke-virtual {v2}, Landroid/app/Activity;->finish()V

    .line 451
    :cond_5
    if-lez v0, :cond_6

    .line 452
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v1

    sput-wide v1, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectAtMs:J

    .line 453
    sput v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->lastDisplayRedirectTarget:I

    .line 454
    const/4 v1, 0x1

    invoke-static {p0, p1, v0, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 455
    return-void

    .line 457
    :cond_6
    new-instance p1, Landroid/content/Intent;

    const-string v0, "com.adayo.launcher.LAUNCH_APP"

    invoke-direct {p1, v0}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 458
    const-string v0, "com.adayo.launcher"

    invoke-virtual {p1, v0}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 459
    const-string v0, "app_pkg"

    const-string v2, "com.adayo.androidauto"

    invoke-virtual {p1, v0, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 460
    const-string v0, "app_cls"

    const-string v2, "com.adayo.androidauto.ui.AAActivity"

    invoke-virtual {p1, v0, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 461
    const/high16 v0, 0x10000000

    invoke-virtual {p1, v0}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 462
    invoke-virtual {p0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V

    .line 463
    const-string p0, "start via launcher"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 464
    return-void
.end method

.method private static startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    .locals 2

    .line 279
    new-instance v0, Landroid/content/Intent;

    if-eqz p1, :cond_0

    invoke-direct {v0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Intent;)V

    goto :goto_0

    :cond_0
    invoke-direct {v0}, Landroid/content/Intent;-><init>()V

    .line 280
    :goto_0
    const-string p1, "com.adayo.androidauto"

    const-string v1, "com.adayo.androidauto.ui.AAActivity"

    invoke-virtual {v0, p1, v1}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 281
    nop

    .line 282
    if-eqz p3, :cond_1

    const/high16 p1, 0x18000000

    goto :goto_1

    :cond_1
    const/high16 p1, 0x10000000

    .line 283
    :goto_1
    invoke-virtual {v0, p1}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    .line 284
    const-string p1, "com.adayo.androidauto.patch.REDIRECTED"

    const/4 p3, 0x1

    invoke-virtual {v0, p1, p3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 285
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p1

    .line 286
    invoke-virtual {p1, p2}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 287
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p3

    invoke-virtual {p1}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p1

    invoke-virtual {p3, v0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 288
    new-instance p1, Ljava/lang/StringBuilder;

    invoke-direct {p1}, Ljava/lang/StringBuilder;-><init>()V

    const-string p3, "start display="

    invoke-virtual {p1, p3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string p2, " bars="

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result p0

    invoke-virtual {p1, p0}, Ljava/lang/StringBuilder;->append(Z)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    const-string p1, "AAWindowPatch"

    invoke-static {p1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 289
    return-void
.end method

.method private static suppressForGrace()V
    .locals 4

    .line 138
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    const-wide/16 v2, 0xbb8

    add-long/2addr v0, v2

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressUntilMs:J

    .line 139
    return-void
.end method

.method public static touch(Landroid/view/SurfaceView;Landroid/graphics/Rect;Landroid/view/MotionEvent;)Landroid/view/MotionEvent;
    .locals 10

    .line 532
    invoke-static {p2}, Landroid/view/MotionEvent;->obtain(Landroid/view/MotionEvent;)Landroid/view/MotionEvent;

    move-result-object v0

    .line 533
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getWidth()I

    move-result v1

    .line 534
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getHeight()I

    move-result v2

    .line 535
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v3

    .line 536
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result p1

    .line 537
    if-lez v1, :cond_2

    if-lez v2, :cond_2

    if-lez v3, :cond_2

    if-gtz p1, :cond_0

    goto/16 :goto_1

    .line 538
    :cond_0
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object p0

    check-cast p0, Landroid/view/View;

    .line 539
    invoke-virtual {p0}, Landroid/view/View;->getWidth()I

    move-result v4

    .line 540
    invoke-virtual {p0}, Landroid/view/View;->getHeight()I

    move-result p0

    .line 541
    nop

    .line 542
    nop

    .line 543
    const/4 v5, 0x0

    if-lez v4, :cond_1

    if-lez p0, :cond_1

    .line 544
    int-to-float v4, v4

    int-to-float v6, v3

    div-float v7, v4, v6

    int-to-float p0, p0

    int-to-float v8, p1

    div-float v9, p0, v8

    invoke-static {v7, v9}, Ljava/lang/Math;->max(FF)F

    move-result v7

    .line 545
    div-float/2addr v4, v7

    sub-float/2addr v6, v4

    invoke-static {v5, v6}, Ljava/lang/Math;->max(FF)F

    move-result v4

    .line 546
    div-float/2addr p0, v7

    sub-float/2addr v8, p0

    invoke-static {v5, v8}, Ljava/lang/Math;->max(FF)F

    move-result v5

    move p0, v5

    move v5, v4

    goto :goto_0

    .line 548
    :cond_1
    move p0, v5

    :goto_0
    new-instance v4, Landroid/graphics/Matrix;

    invoke-direct {v4}, Landroid/graphics/Matrix;-><init>()V

    .line 549
    int-to-float v3, v3

    int-to-float v6, v1

    div-float/2addr v3, v6

    int-to-float p1, p1

    int-to-float v6, v2

    div-float/2addr p1, v6

    invoke-virtual {v4, v3, p1}, Landroid/graphics/Matrix;->setScale(FF)V

    .line 550
    neg-float p1, v5

    const/high16 v3, 0x40000000    # 2.0f

    div-float/2addr p1, v3

    neg-float v6, p0

    div-float/2addr v6, v3

    invoke-virtual {v4, p1, v6}, Landroid/graphics/Matrix;->postTranslate(FF)Z

    .line 551
    invoke-virtual {v0, v4}, Landroid/view/MotionEvent;->transform(Landroid/graphics/Matrix;)V

    .line 552
    new-instance p1, Ljava/lang/StringBuilder;

    invoke-direct {p1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "action="

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p2}, Landroid/view/MotionEvent;->getActionMasked()I

    move-result v3

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string v3, " local="

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p2}, Landroid/view/MotionEvent;->getX()F

    move-result v3

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string v3, ","

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p2}, Landroid/view/MotionEvent;->getY()F

    move-result p2

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string p2, " surface="

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string p2, "x"

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string p2, " margin="

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v5}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, p0}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, " mapped="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    .line 555
    invoke-virtual {v0}, Landroid/view/MotionEvent;->getX()F

    move-result p1

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {v0}, Landroid/view/MotionEvent;->getY()F

    move-result p1

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    .line 552
    const-string p1, "AAWindowPatch"

    invoke-static {p1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 556
    return-object v0

    .line 537
    :cond_2
    :goto_1
    return-object v0
.end method

.method public static track(Landroid/app/Activity;)V
    .locals 2

    .line 32
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, p0}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    .line 33
    if-nez p0, :cond_0

    .line 34
    const/4 p0, 0x0

    sput-boolean p0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activityVisible:Z

    .line 35
    const/4 p0, -0x1

    sput p0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activeDisplayId:I

    .line 36
    return-void

    .line 39
    :cond_0
    :try_start_0
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object p0

    invoke-interface {p0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object p0

    invoke-virtual {p0}, Landroid/view/Display;->getDisplayId()I

    move-result p0

    sput p0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activeDisplayId:I

    .line 40
    const/4 p0, 0x1

    sput-boolean p0, Lcom/adayo/androidauto/patch/AAWindowPatch;->activityVisible:Z
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 43
    goto :goto_0

    .line 41
    :catch_0
    move-exception p0

    .line 42
    const-string v0, "AAWindowPatch"

    const-string v1, "track display failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 44
    :goto_0
    return-void
.end method

.method private static uiSuppressed()Z
    .locals 4

    .line 92
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    sget-wide v2, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressUntilMs:J

    cmp-long v0, v0, v2

    if-gez v0, :cond_0

    const/4 v0, 0x1

    goto :goto_0

    :cond_0
    const/4 v0, 0x0

    :goto_0
    return v0
.end method

.method public static videoHeight(Landroid/content/Context;)I
    .locals 0

    .line 242
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result p0

    if-eqz p0, :cond_0

    const/16 p0, 0x360

    goto :goto_0

    :cond_0
    const/16 p0, 0x361

    :goto_0
    return p0
.end method

.method public static videoHeightMm(Landroid/content/Context;)I
    .locals 0

    .line 250
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    const/16 p0, 0x80

    return p0
.end method

.method public static videoWidth(Landroid/content/Context;)I
    .locals 0

    .line 238
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result p0

    if-eqz p0, :cond_0

    const/16 p0, 0x780

    goto :goto_0

    :cond_0
    const/16 p0, 0x52f

    :goto_0
    return p0
.end method

.method public static videoWidthMm(Landroid/content/Context;)I
    .locals 0

    .line 246
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result p0

    if-eqz p0, :cond_0

    const/16 p0, 0x11d

    goto :goto_0

    :cond_0
    const/16 p0, 0xc5

    :goto_0
    return p0
.end method

.method public static viewport(Landroid/view/SurfaceView;Landroid/graphics/Rect;)Landroid/graphics/Rect;
    .locals 10

    .line 474
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object v0

    check-cast v0, Landroid/view/View;

    .line 475
    invoke-virtual {v0}, Landroid/view/View;->getWidth()I

    move-result v1

    .line 476
    invoke-virtual {v0}, Landroid/view/View;->getHeight()I

    move-result v0

    .line 477
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v2

    .line 478
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result v3

    .line 479
    if-lez v1, :cond_4

    if-lez v0, :cond_4

    if-lez v2, :cond_4

    if-gtz v3, :cond_0

    goto/16 :goto_2

    .line 484
    :cond_0
    int-to-long v4, v1

    int-to-long v6, v3

    mul-long/2addr v4, v6

    int-to-long v8, v0

    int-to-long v2, v2

    mul-long/2addr v8, v2

    cmp-long p0, v4, v8

    if-ltz p0, :cond_2

    .line 485
    nop

    .line 486
    div-long/2addr v4, v2

    long-to-int p0, v4

    .line 487
    div-int/lit8 p0, p0, 0x2

    mul-int/lit8 p0, p0, 0x2

    .line 488
    if-ge p0, v0, :cond_1

    goto :goto_0

    :cond_1
    move v2, p0

    move p0, v1

    goto :goto_1

    .line 490
    :cond_2
    nop

    .line 491
    div-long/2addr v8, v6

    long-to-int p0, v8

    .line 492
    div-int/lit8 p0, p0, 0x2

    mul-int/lit8 p0, p0, 0x2

    .line 493
    if-ge p0, v1, :cond_3

    .line 495
    :goto_0
    move v2, v0

    move p0, v1

    goto :goto_1

    .line 493
    :cond_3
    move v2, v0

    .line 495
    :goto_1
    sub-int v3, v1, p0

    div-int/lit8 v3, v3, 0x2

    .line 496
    sub-int v4, v0, v2

    div-int/lit8 v4, v4, 0x2

    .line 497
    new-instance v5, Landroid/graphics/Rect;

    add-int/2addr p0, v3

    add-int/2addr v2, v4

    invoke-direct {v5, v3, v4, p0, v2}, Landroid/graphics/Rect;-><init>(IIII)V

    .line 498
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v2, "parent="

    invoke-virtual {p0, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v1, "x"

    invoke-virtual {p0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, " video="

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, " viewport="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    const-string p1, "AAWindowPatch"

    invoke-static {p1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 499
    return-object v5

    .line 480
    :cond_4
    :goto_2
    new-instance p1, Landroid/graphics/Rect;

    invoke-virtual {p0}, Landroid/view/SurfaceView;->getWidth()I

    move-result v0

    const/4 v1, 0x1

    invoke-static {v1, v0}, Ljava/lang/Math;->max(II)I

    move-result v0

    invoke-virtual {p0}, Landroid/view/SurfaceView;->getHeight()I

    move-result p0

    invoke-static {v1, p0}, Ljava/lang/Math;->max(II)I

    move-result p0

    const/4 v1, 0x0

    invoke-direct {p1, v1, v1, v0, p0}, Landroid/graphics/Rect;-><init>(IIII)V

    return-object p1
.end method

.method private static watchAccOff(Landroid/content/Context;)V
    .locals 4

    .line 148
    sget-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->receiverRegistered:Z

    if-eqz v0, :cond_0

    return-void

    .line 149
    :cond_0
    const/4 v0, 0x1

    sput-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->receiverRegistered:Z

    .line 150
    new-instance v1, Landroid/content/IntentFilter;

    invoke-direct {v1}, Landroid/content/IntentFilter;-><init>()V

    .line 151
    const-string v2, "com.device.accoff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 152
    const-string v2, "com.device.poweroff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 153
    const-string v2, "com.device.accon"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 154
    const-string v2, "com.device.poweron"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 155
    new-instance v2, Lcom/adayo/androidauto/patch/AAWindowPatch$1;

    invoke-direct {v2}, Lcom/adayo/androidauto/patch/AAWindowPatch$1;-><init>()V

    .line 175
    new-instance v3, Lcom/adayo/androidauto/patch/AAWindowPatch$2;

    invoke-direct {v3, p0, v2, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch$2;-><init>(Landroid/content/Context;Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)V

    .line 181
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;

    move-result-object p0

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v1

    if-ne p0, v1, :cond_1

    .line 182
    invoke-interface {v3}, Ljava/lang/Runnable;->run()V

    .line 183
    sput-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->accWatchReady:Z

    goto :goto_0

    .line 185
    :cond_1
    new-instance p0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v0

    invoke-direct {p0, v0}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    new-instance v0, Lcom/adayo/androidauto/patch/AAWindowPatch$3;

    invoke-direct {v0, v3}, Lcom/adayo/androidauto/patch/AAWindowPatch$3;-><init>(Ljava/lang/Runnable;)V

    invoke-virtual {p0, v0}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z

    .line 193
    :goto_0
    return-void
.end method

.method private static windowDisplay(Landroid/content/Context;)I
    .locals 5

    .line 267
    const-string v0, "display"

    invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Landroid/hardware/display/DisplayManager;

    .line 268
    if-eqz p0, :cond_1

    .line 269
    invoke-virtual {p0}, Landroid/hardware/display/DisplayManager;->getDisplays()[Landroid/view/Display;

    move-result-object p0

    array-length v0, p0

    const/4 v1, 0x0

    :goto_0
    if-ge v1, v0, :cond_1

    aget-object v2, p0, v1

    .line 270
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-lez v3, :cond_0

    invoke-virtual {v2}, Landroid/view/Display;->getName()Ljava/lang/String;

    move-result-object v3

    const-string v4, "ActivityViewVirtualDisplay@"

    invoke-virtual {v3, v4}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v3

    if-eqz v3, :cond_0

    .line 271
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result p0

    return p0

    .line 269
    :cond_0
    add-int/lit8 v1, v1, 0x1

    goto :goto_0

    .line 275
    :cond_1
    const/4 p0, -0x1

    return p0
.end method
