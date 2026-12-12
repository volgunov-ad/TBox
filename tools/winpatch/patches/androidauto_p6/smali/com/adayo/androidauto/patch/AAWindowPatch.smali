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

.field static final LAYOUT_KEY:Ljava/lang/String; = "tbox_winpatch_layout"

.field private static final POWER_OFF:Ljava/lang/String; = "com.device.poweroff"

.field private static final POWER_ON:Ljava/lang/String; = "com.device.poweron"

.field private static final REDIRECTED:Ljava/lang/String; = "com.adayo.androidauto.patch.REDIRECTED"

.field private static final SUPPRESS_MS:J = 0xbb8L

.field private static final WINDOW_HEIGHT:I = 0x361

.field private static final WINDOW_HEIGHT_MM:I = 0x80

.field private static final WINDOW_WIDTH:I = 0x52f

.field private static final WINDOW_WIDTH_MM:I = 0xc5

.field private static volatile accWatchReady:Z

.field private static current:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Landroid/app/Activity;",
            ">;"
        }
    .end annotation
.end field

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

    .line 76
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressUntilMs:J

    .line 77
    return-void
.end method

.method private static alreadyRedirected(Landroid/app/Activity;)Z
    .locals 2

    .line 234
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    .line 235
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

    .line 422
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object v0

    check-cast v0, Landroid/view/ViewGroup;

    .line 423
    const/4 v1, 0x1

    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setClipChildren(Z)V

    .line 424
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setClipToPadding(Z)V

    .line 425
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v1

    check-cast v1, Landroid/view/ViewGroup$MarginLayoutParams;

    .line 426
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getWidth()I

    move-result v2

    .line 427
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getHeight()I

    move-result v0

    .line 428
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->width:I

    .line 429
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->height:I

    .line 430
    iget v3, p1, Landroid/graphics/Rect;->left:I

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I

    .line 431
    iget v3, p1, Landroid/graphics/Rect;->top:I

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I

    .line 432
    iget v3, p1, Landroid/graphics/Rect;->right:I

    sub-int v3, v2, v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->rightMargin:I

    .line 433
    iget v3, p1, Landroid/graphics/Rect;->bottom:I

    sub-int v3, v0, v3

    iput v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    .line 434
    invoke-virtual {p0, v1}, Landroid/view/SurfaceView;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    .line 435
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

    .line 438
    return-void
.end method

.method public static barsMode(Landroid/content/Context;)Z
    .locals 2

    .line 172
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

    .line 173
    :catch_0
    move-exception p0

    .line 174
    const-string v0, "AAWindowPatch"

    const-string v1, "layout read failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 175
    const/4 p0, 0x0

    return p0
.end method

.method public static ensureWindow(Landroid/app/Activity;)V
    .locals 4

    .line 298
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 299
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    if-eqz v0, :cond_1

    .line 300
    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-nez v0, :cond_0

    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 301
    :cond_0
    return-void

    .line 303
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 304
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

    .line 305
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v1

    if-eqz v1, :cond_5

    .line 306
    if-nez v0, :cond_2

    .line 307
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->keepBars(Landroid/app/Activity;)V

    .line 308
    return-void

    .line 310
    :cond_2
    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-nez v0, :cond_4

    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_3

    goto :goto_1

    .line 315
    :cond_3
    :try_start_0
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 316
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v0

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    const/4 v1, 0x0

    invoke-static {v0, p0, v1, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 319
    goto :goto_0

    .line 317
    :catch_0
    move-exception p0

    .line 318
    const-string v0, "bars redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 320
    :goto_0
    return-void

    .line 311
    :cond_4
    :goto_1
    const-string p0, "bars redirect did not reach the main display"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 312
    return-void

    .line 322
    :cond_5
    if-nez v0, :cond_9

    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z

    move-result v0

    if-eqz v0, :cond_6

    goto :goto_3

    .line 323
    :cond_6
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_7

    .line 324
    const-string p0, "redirect did not reach window; refusing retry"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 325
    return-void

    .line 327
    :cond_7
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v0

    .line 328
    if-gez v0, :cond_8

    .line 329
    const-string p0, "launcher window unavailable; refusing redirect"

    invoke-static {v2, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 330
    return-void

    .line 333
    :cond_8
    :try_start_1
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 334
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v1

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    const/4 v3, 0x1

    invoke-static {v1, p0, v0, v3}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 337
    goto :goto_2

    .line 335
    :catch_1
    move-exception p0

    .line 336
    const-string v0, "window redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 338
    :goto_2
    return-void

    .line 322
    :cond_9
    :goto_3
    return-void
.end method

.method public static interceptOnCreate(Landroid/app/Activity;)Z
    .locals 6

    .line 239
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 240
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    const/4 v1, 0x1

    const-string v2, "AAWindowPatch"

    if-eqz v0, :cond_0

    .line 241
    const-string v0, "interceptOnCreate suppressed, acc off"

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 242
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 243
    return v1

    .line 245
    :cond_0
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->notifyLauncherConnected(Landroid/content/Context;)V

    .line 246
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 247
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v3

    const/4 v4, 0x0

    if-eqz v3, :cond_3

    .line 248
    if-nez v0, :cond_1

    .line 249
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->keepBars(Landroid/app/Activity;)V

    .line 250
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 251
    return v4

    .line 253
    :cond_1
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v3

    if-eqz v3, :cond_2

    .line 254
    const-string v0, "interceptOnCreate: bars redirect did not reach the main display"

    invoke-static {v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 255
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 256
    return v4

    .line 259
    :cond_2
    :try_start_0
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 260
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v3

    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object v5

    invoke-static {v3, v5, v4, v4}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 261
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

    .line 262
    return v1

    .line 263
    :catch_0
    move-exception v0

    .line 264
    const-string v1, "interceptOnCreate bars redirect failed"

    invoke-static {v2, v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 265
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 266
    return v4

    .line 269
    :cond_3
    if-lez v0, :cond_4

    .line 270
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 271
    return v4

    .line 273
    :cond_4
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object v0

    .line 274
    if-eqz v0, :cond_5

    const-string v3, "com.adayo.androidauto.patch.REDIRECTED"

    invoke-virtual {v0, v3, v4}, Landroid/content/Intent;->getBooleanExtra(Ljava/lang/String;Z)Z

    move-result v3

    if-eqz v3, :cond_5

    .line 275
    const-string v0, "interceptOnCreate: redirect did not reach window; refusing retry"

    invoke-static {v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 276
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 277
    return v4

    .line 279
    :cond_5
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v3

    .line 280
    if-gtz v3, :cond_6

    .line 281
    const-string v0, "interceptOnCreate: launcher window unavailable; allowing display=0"

    invoke-static {v2, v0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 282
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 283
    return v4

    .line 286
    :cond_6
    :try_start_1
    invoke-virtual {p0}, Landroid/app/Activity;->finish()V

    .line 287
    invoke-virtual {p0}, Landroid/app/Activity;->getApplicationContext()Landroid/content/Context;

    move-result-object v5

    invoke-static {v5, v0, v3, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 288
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

    .line 289
    return v1

    .line 290
    :catch_1
    move-exception v0

    .line 291
    const-string v1, "interceptOnCreate redirect failed"

    invoke-static {v2, v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 292
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->track(Landroid/app/Activity;)V

    .line 293
    return v4
.end method

.method public static keepBars(Landroid/app/Activity;)V
    .locals 1

    .line 197
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-nez v0, :cond_0

    return-void

    .line 198
    :cond_0
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    if-eqz v0, :cond_1

    return-void

    .line 199
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;

    move-result-object p0

    .line 200
    const/16 v0, 0x600

    invoke-virtual {p0, v0}, Landroid/view/Window;->clearFlags(I)V

    .line 202
    const v0, -0x7ffff800

    invoke-virtual {p0, v0}, Landroid/view/Window;->addFlags(I)V

    .line 204
    invoke-virtual {p0}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object p0

    const/4 v0, 0x0

    invoke-virtual {p0, v0}, Landroid/view/View;->setSystemUiVisibility(I)V

    .line 205
    const-string p0, "AAWindowPatch"

    const-string v0, "keepBars"

    invoke-static {p0, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 206
    return-void
.end method

.method public static notifyLauncherConnected(Landroid/content/Context;)V
    .locals 4

    .line 143
    const-string v0, "AAWindowPatch"

    new-instance v1, Landroid/content/Intent;

    const-string v2, "com.adayo.androidauto.action.NOTIFY_ANDROID_AUTO_CONNECT_STATUS"

    invoke-direct {v1, v2}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 144
    const-string v2, "connect_status"

    const/4 v3, 0x1

    invoke-virtual {v1, v2, v3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 145
    const-string v2, "connectStatus"

    invoke-virtual {v1, v2, v3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 147
    :try_start_0
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {p0, v1}, Landroid/content/Context;->sendBroadcast(Landroid/content/Intent;)V

    .line 148
    const-string p0, "launcher icon connected"

    invoke-static {v0, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 151
    goto :goto_0

    .line 149
    :catch_0
    move-exception p0

    .line 150
    const-string v1, "launcher icon notify failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 152
    :goto_0
    return-void
.end method

.method private static releaseUi(Landroid/content/Context;)V
    .locals 2

    .line 155
    sget-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 156
    if-eqz v0, :cond_0

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_0

    .line 157
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 159
    :cond_0
    new-instance v0, Landroid/content/Intent;

    const-string v1, "android.intent.action.MAIN"

    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 160
    const-string v1, "android.intent.category.HOME"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addCategory(Ljava/lang/String;)Landroid/content/Intent;

    .line 161
    const-string v1, "com.adayo.launcher"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 162
    const/high16 v1, 0x10000000

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 164
    :try_start_0
    invoke-virtual {p0, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 167
    goto :goto_0

    .line 165
    :catch_0
    move-exception p0

    .line 166
    const-string v0, "AAWindowPatch"

    const-string v1, "home after acc off failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 168
    :goto_0
    return-void
.end method

.method public static start(Landroid/content/Context;Landroid/content/Intent;)V
    .locals 3

    .line 341
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->watchAccOff(Landroid/content/Context;)V

    .line 342
    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->uiSuppressed()Z

    move-result v0

    const-string v1, "AAWindowPatch"

    if-eqz v0, :cond_0

    .line 343
    const-string p0, "start suppressed, acc off"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 344
    return-void

    .line 346
    :cond_0
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-eqz v0, :cond_2

    .line 347
    sget-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 348
    if-eqz v0, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_1

    .line 349
    invoke-virtual {v0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v1

    invoke-interface {v1}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v1

    invoke-virtual {v1}, Landroid/view/Display;->getDisplayId()I

    move-result v1

    .line 350
    if-eqz v1, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 352
    :cond_1
    const/4 v0, 0x0

    invoke-static {p0, p1, v0, v0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 353
    return-void

    .line 355
    :cond_2
    sget-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 356
    if-eqz v0, :cond_4

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v2

    if-nez v2, :cond_4

    .line 357
    invoke-virtual {v0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v2

    invoke-interface {v2}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v2

    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result v2

    .line 358
    if-lez v2, :cond_3

    .line 359
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object v0

    .line 360
    invoke-virtual {v0, v2}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 361
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {v0}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object v0

    invoke-virtual {p0, p1, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 362
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "start existing window display="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 363
    return-void

    .line 365
    :cond_3
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 367
    :cond_4
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->windowDisplay(Landroid/content/Context;)I

    move-result v0

    .line 368
    if-lez v0, :cond_5

    .line 369
    const/4 v1, 0x1

    invoke-static {p0, p1, v0, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 370
    return-void

    .line 372
    :cond_5
    new-instance p1, Landroid/content/Intent;

    const-string v0, "com.adayo.launcher.LAUNCH_APP"

    invoke-direct {p1, v0}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 373
    const-string v0, "com.adayo.launcher"

    invoke-virtual {p1, v0}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 374
    const-string v0, "app_pkg"

    const-string v2, "com.adayo.androidauto"

    invoke-virtual {p1, v0, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 375
    const-string v0, "app_cls"

    const-string v2, "com.adayo.androidauto.ui.AAActivity"

    invoke-virtual {p1, v0, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 376
    const/high16 v0, 0x10000000

    invoke-virtual {p1, v0}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 377
    invoke-virtual {p0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V

    .line 378
    const-string p0, "start via launcher"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 379
    return-void
.end method

.method private static startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    .locals 2

    .line 221
    new-instance v0, Landroid/content/Intent;

    if-eqz p1, :cond_0

    invoke-direct {v0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Intent;)V

    goto :goto_0

    :cond_0
    invoke-direct {v0}, Landroid/content/Intent;-><init>()V

    .line 222
    :goto_0
    const-string p1, "com.adayo.androidauto"

    const-string v1, "com.adayo.androidauto.ui.AAActivity"

    invoke-virtual {v0, p1, v1}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 223
    nop

    .line 224
    if-eqz p3, :cond_1

    const/high16 p1, 0x18000000

    goto :goto_1

    :cond_1
    const/high16 p1, 0x10000000

    .line 225
    :goto_1
    invoke-virtual {v0, p1}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    .line 226
    const-string p1, "com.adayo.androidauto.patch.REDIRECTED"

    const/4 p3, 0x1

    invoke-virtual {v0, p1, p3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 227
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p1

    .line 228
    invoke-virtual {p1, p2}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 229
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p3

    invoke-virtual {p1}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p1

    invoke-virtual {p3, v0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 230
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

    .line 231
    return-void
.end method

.method private static suppressForGrace()V
    .locals 4

    .line 80
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    const-wide/16 v2, 0xbb8

    add-long/2addr v0, v2

    sput-wide v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->suppressUntilMs:J

    .line 81
    return-void
.end method

.method public static touch(Landroid/view/SurfaceView;Landroid/graphics/Rect;Landroid/view/MotionEvent;)Landroid/view/MotionEvent;
    .locals 10

    .line 447
    invoke-static {p2}, Landroid/view/MotionEvent;->obtain(Landroid/view/MotionEvent;)Landroid/view/MotionEvent;

    move-result-object v0

    .line 448
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getWidth()I

    move-result v1

    .line 449
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getHeight()I

    move-result v2

    .line 450
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v3

    .line 451
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result p1

    .line 452
    if-lez v1, :cond_2

    if-lez v2, :cond_2

    if-lez v3, :cond_2

    if-gtz p1, :cond_0

    goto/16 :goto_1

    .line 453
    :cond_0
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object p0

    check-cast p0, Landroid/view/View;

    .line 454
    invoke-virtual {p0}, Landroid/view/View;->getWidth()I

    move-result v4

    .line 455
    invoke-virtual {p0}, Landroid/view/View;->getHeight()I

    move-result p0

    .line 456
    nop

    .line 457
    nop

    .line 458
    const/4 v5, 0x0

    if-lez v4, :cond_1

    if-lez p0, :cond_1

    .line 459
    int-to-float v4, v4

    int-to-float v6, v3

    div-float v7, v4, v6

    int-to-float p0, p0

    int-to-float v8, p1

    div-float v9, p0, v8

    invoke-static {v7, v9}, Ljava/lang/Math;->max(FF)F

    move-result v7

    .line 460
    div-float/2addr v4, v7

    sub-float/2addr v6, v4

    invoke-static {v5, v6}, Ljava/lang/Math;->max(FF)F

    move-result v4

    .line 461
    div-float/2addr p0, v7

    sub-float/2addr v8, p0

    invoke-static {v5, v8}, Ljava/lang/Math;->max(FF)F

    move-result v5

    move p0, v5

    move v5, v4

    goto :goto_0

    .line 463
    :cond_1
    move p0, v5

    :goto_0
    new-instance v4, Landroid/graphics/Matrix;

    invoke-direct {v4}, Landroid/graphics/Matrix;-><init>()V

    .line 464
    int-to-float v3, v3

    int-to-float v6, v1

    div-float/2addr v3, v6

    int-to-float p1, p1

    int-to-float v6, v2

    div-float/2addr p1, v6

    invoke-virtual {v4, v3, p1}, Landroid/graphics/Matrix;->setScale(FF)V

    .line 465
    neg-float p1, v5

    const/high16 v3, 0x40000000    # 2.0f

    div-float/2addr p1, v3

    neg-float v6, p0

    div-float/2addr v6, v3

    invoke-virtual {v4, p1, v6}, Landroid/graphics/Matrix;->postTranslate(FF)Z

    .line 466
    invoke-virtual {v0, v4}, Landroid/view/MotionEvent;->transform(Landroid/graphics/Matrix;)V

    .line 467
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

    .line 470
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

    .line 467
    const-string p1, "AAWindowPatch"

    invoke-static {p1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 471
    return-object v0

    .line 452
    :cond_2
    :goto_1
    return-object v0
.end method

.method public static track(Landroid/app/Activity;)V
    .locals 1

    .line 32
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, p0}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->current:Ljava/lang/ref/WeakReference;

    .line 33
    return-void
.end method

.method private static uiSuppressed()Z
    .locals 4

    .line 72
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

    .line 184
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

    .line 192
    invoke-static {p0}, Lcom/adayo/androidauto/patch/AAWindowPatch;->barsMode(Landroid/content/Context;)Z

    const/16 p0, 0x80

    return p0
.end method

.method public static videoWidth(Landroid/content/Context;)I
    .locals 0

    .line 180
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

    .line 188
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

    .line 389
    invoke-virtual {p0}, Landroid/view/SurfaceView;->getParent()Landroid/view/ViewParent;

    move-result-object v0

    check-cast v0, Landroid/view/View;

    .line 390
    invoke-virtual {v0}, Landroid/view/View;->getWidth()I

    move-result v1

    .line 391
    invoke-virtual {v0}, Landroid/view/View;->getHeight()I

    move-result v0

    .line 392
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v2

    .line 393
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result v3

    .line 394
    if-lez v1, :cond_4

    if-lez v0, :cond_4

    if-lez v2, :cond_4

    if-gtz v3, :cond_0

    goto/16 :goto_2

    .line 399
    :cond_0
    int-to-long v4, v1

    int-to-long v6, v3

    mul-long/2addr v4, v6

    int-to-long v8, v0

    int-to-long v2, v2

    mul-long/2addr v8, v2

    cmp-long p0, v4, v8

    if-ltz p0, :cond_2

    .line 400
    nop

    .line 401
    div-long/2addr v4, v2

    long-to-int p0, v4

    .line 402
    div-int/lit8 p0, p0, 0x2

    mul-int/lit8 p0, p0, 0x2

    .line 403
    if-ge p0, v0, :cond_1

    goto :goto_0

    :cond_1
    move v2, p0

    move p0, v1

    goto :goto_1

    .line 405
    :cond_2
    nop

    .line 406
    div-long/2addr v8, v6

    long-to-int p0, v8

    .line 407
    div-int/lit8 p0, p0, 0x2

    mul-int/lit8 p0, p0, 0x2

    .line 408
    if-ge p0, v1, :cond_3

    .line 410
    :goto_0
    move v2, v0

    move p0, v1

    goto :goto_1

    .line 408
    :cond_3
    move v2, v0

    .line 410
    :goto_1
    sub-int v3, v1, p0

    div-int/lit8 v3, v3, 0x2

    .line 411
    sub-int v4, v0, v2

    div-int/lit8 v4, v4, 0x2

    .line 412
    new-instance v5, Landroid/graphics/Rect;

    add-int/2addr p0, v3

    add-int/2addr v2, v4

    invoke-direct {v5, v3, v4, p0, v2}, Landroid/graphics/Rect;-><init>(IIII)V

    .line 413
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

    .line 414
    return-object v5

    .line 395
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

    .line 90
    sget-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->receiverRegistered:Z

    if-eqz v0, :cond_0

    return-void

    .line 91
    :cond_0
    const/4 v0, 0x1

    sput-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->receiverRegistered:Z

    .line 92
    new-instance v1, Landroid/content/IntentFilter;

    invoke-direct {v1}, Landroid/content/IntentFilter;-><init>()V

    .line 93
    const-string v2, "com.device.accoff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 94
    const-string v2, "com.device.poweroff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 95
    const-string v2, "com.device.accon"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 96
    const-string v2, "com.device.poweron"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 97
    new-instance v2, Lcom/adayo/androidauto/patch/AAWindowPatch$1;

    invoke-direct {v2}, Lcom/adayo/androidauto/patch/AAWindowPatch$1;-><init>()V

    .line 117
    new-instance v3, Lcom/adayo/androidauto/patch/AAWindowPatch$2;

    invoke-direct {v3, p0, v2, v1}, Lcom/adayo/androidauto/patch/AAWindowPatch$2;-><init>(Landroid/content/Context;Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)V

    .line 123
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;

    move-result-object p0

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v1

    if-ne p0, v1, :cond_1

    .line 124
    invoke-interface {v3}, Ljava/lang/Runnable;->run()V

    .line 125
    sput-boolean v0, Lcom/adayo/androidauto/patch/AAWindowPatch;->accWatchReady:Z

    goto :goto_0

    .line 127
    :cond_1
    new-instance p0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v0

    invoke-direct {p0, v0}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    new-instance v0, Lcom/adayo/androidauto/patch/AAWindowPatch$3;

    invoke-direct {v0, v3}, Lcom/adayo/androidauto/patch/AAWindowPatch$3;-><init>(Ljava/lang/Runnable;)V

    invoke-virtual {p0, v0}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z

    .line 135
    :goto_0
    return-void
.end method

.method private static windowDisplay(Landroid/content/Context;)I
    .locals 5

    .line 209
    const-string v0, "display"

    invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Landroid/hardware/display/DisplayManager;

    .line 210
    if-eqz p0, :cond_1

    .line 211
    invoke-virtual {p0}, Landroid/hardware/display/DisplayManager;->getDisplays()[Landroid/view/Display;

    move-result-object p0

    array-length v0, p0

    const/4 v1, 0x0

    :goto_0
    if-ge v1, v0, :cond_1

    aget-object v2, p0, v1

    .line 212
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-lez v3, :cond_0

    invoke-virtual {v2}, Landroid/view/Display;->getName()Ljava/lang/String;

    move-result-object v3

    const-string v4, "ActivityViewVirtualDisplay@"

    invoke-virtual {v3, v4}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v3

    if-eqz v3, :cond_0

    .line 213
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result p0

    return p0

    .line 211
    :cond_0
    add-int/lit8 v1, v1, 0x1

    goto :goto_0

    .line 217
    :cond_1
    const/4 p0, -0x1

    return p0
.end method
