.class public final Lcom/adayo/carplay/view/patch/WindowSurface;
.super Landroid/view/SurfaceView;
.source "WindowSurface.java"


# static fields
.field private static final ACC_OFF:Ljava/lang/String; = "com.device.accoff"

.field private static final ACC_ON:Ljava/lang/String; = "com.device.accon"

.field private static final LAYOUT_KEY:Ljava/lang/String; = "tbox_winpatch_layout"

.field private static final NONE:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Landroid/app/Activity;",
            ">;"
        }
    .end annotation
.end field

.field private static final POWER_OFF:Ljava/lang/String; = "com.device.poweroff"

.field private static final POWER_ON:Ljava/lang/String; = "com.device.poweron"

.field private static final REDIRECTED:Ljava/lang/String; = "com.adayo.carplay.view.patch.REDIRECTED"

.field private static final STANDBY_HEIGHT_BARS:I = 0x360

.field private static final STANDBY_HEIGHT_WINDOW:I = 0x438

.field private static final STANDBY_LOCK:Ljava/lang/Object;

.field private static final STANDBY_WIDTH:I = 0x780

.field private static final SUPPRESS_MS:J = 0xbb8L

.field private static volatile accWatchReady:Z

.field private static volatile pendingSurfaceId:J

.field private static receiverRegistered:Z

.field private static volatile releaseVideo:Z

.field private static retiredHeight:I

.field private static retiredReader:Landroid/media/ImageReader;

.field private static retiredSurface:Landroid/view/Surface;

.field private static retiredWidth:I

.field private static volatile shown:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Landroid/app/Activity;",
            ">;"
        }
    .end annotation
.end field

.field private static standbyHandler:Landroid/os/Handler;

.field private static standbyHeight:I

.field private static standbyReader:Landroid/media/ImageReader;

.field private static standbySurface:Landroid/view/Surface;

.field private static standbyThread:Landroid/os/HandlerThread;

.field private static standbyWidth:I

.field private static volatile suppressUntilMs:J


# instance fields
.field private lastX:I

.field private lastY:I

.field private tracking:Z


# direct methods
.method static constructor <clinit>()V
    .locals 2

    .line 39
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 46
    new-instance v0, Ljava/lang/ref/WeakReference;

    const/4 v1, 0x0

    invoke-direct {v0, v1}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->NONE:Ljava/lang/ref/WeakReference;

    .line 47
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->NONE:Ljava/lang/ref/WeakReference;

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    .line 60
    new-instance v0, Ljava/lang/Object;

    invoke-direct {v0}, Ljava/lang/Object;-><init>()V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->STANDBY_LOCK:Ljava/lang/Object;

    return-void
.end method

.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .locals 0

    .line 315
    invoke-direct {p0, p1, p2}, Landroid/view/SurfaceView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V

    .line 316
    return-void
.end method

.method static synthetic access$000()Z
    .locals 1

    .line 35
    sget-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    return v0
.end method

.method static synthetic access$002(Z)Z
    .locals 0

    .line 35
    sput-boolean p0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    return p0
.end method

.method static synthetic access$100()V
    .locals 0

    .line 35
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->allowUi()V

    return-void
.end method

.method static synthetic access$200()V
    .locals 0

    .line 35
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressForGrace()V

    return-void
.end method

.method static synthetic access$300(Landroid/content/Context;)V
    .locals 0

    .line 35
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseUi(Landroid/content/Context;)V

    return-void
.end method

.method private static allowUi()V
    .locals 2

    .line 77
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressUntilMs:J

    .line 78
    return-void
.end method

.method private static alreadyRedirected(Landroid/app/Activity;)Z
    .locals 2

    .line 353
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    .line 354
    const/4 v0, 0x0

    if-eqz p0, :cond_0

    const-string v1, "com.adayo.carplay.view.patch.REDIRECTED"

    invoke-virtual {p0, v1, v0}, Landroid/content/Intent;->getBooleanExtra(Ljava/lang/String;Z)Z

    move-result p0

    if-eqz p0, :cond_0

    const/4 v0, 0x1

    :cond_0
    return v0
.end method

.method public static barsMode(Landroid/content/Context;)Z
    .locals 2

    .line 290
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

    .line 291
    :catch_0
    move-exception p0

    .line 292
    const-string v0, "CPViewPatch"

    const-string v1, "layout read failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 293
    const/4 p0, 0x0

    return p0
.end method

.method private static findWindowDisplayId(Landroid/content/Context;)I
    .locals 5

    .line 319
    const-string v0, "display"

    invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Landroid/hardware/display/DisplayManager;

    .line 320
    if-eqz p0, :cond_1

    .line 321
    invoke-virtual {p0}, Landroid/hardware/display/DisplayManager;->getDisplays()[Landroid/view/Display;

    move-result-object p0

    array-length v0, p0

    const/4 v1, 0x0

    :goto_0
    if-ge v1, v0, :cond_1

    aget-object v2, p0, v1

    .line 322
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-lez v3, :cond_0

    invoke-virtual {v2}, Landroid/view/Display;->getName()Ljava/lang/String;

    move-result-object v3

    const-string v4, "ActivityViewVirtualDisplay@"

    invoke-virtual {v3, v4}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v3

    if-eqz v3, :cond_0

    .line 323
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result p0

    return p0

    .line 321
    :cond_0
    add-int/lit8 v1, v1, 0x1

    goto :goto_0

    .line 327
    :cond_1
    const/4 p0, -0x1

    return p0
.end method

.method public static interceptOnCreate(Lcom/adayo/carplay/view/ui/activity/MainActivity;)Z
    .locals 8

    .line 358
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->watchAccOff(Landroid/content/Context;)V

    .line 359
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, p0}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    .line 360
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->uiSuppressed()Z

    move-result v0

    const/4 v1, 0x1

    const-string v2, "CPViewPatch"

    const/4 v3, 0x0

    if-eqz v0, :cond_0

    .line 361
    const-string v0, "interceptOnCreate suppressed, acc off"

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 362
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 363
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 364
    return v1

    .line 366
    :cond_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 367
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getIntent()Landroid/content/Intent;

    move-result-object v4

    .line 368
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v5

    if-eqz v5, :cond_3

    .line 369
    if-nez v0, :cond_1

    .line 370
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->keepBars(Landroid/app/Activity;)V

    .line 371
    return v3

    .line 373
    :cond_1
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v5

    if-eqz v5, :cond_2

    .line 374
    const-string p0, "interceptOnCreate: bars redirect did not reach the main display"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 375
    return v3

    .line 377
    :cond_2
    invoke-static {v4}, Lcom/adayo/carplay/view/patch/WindowSurface;->rememberSurfaceId(Landroid/content/Intent;)V

    .line 378
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 379
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 381
    :try_start_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-static {p0, v4, v3, v3}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 382
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "interceptOnCreate display="

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, " -> main"

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v2, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 385
    goto :goto_0

    .line 383
    :catch_0
    move-exception p0

    .line 384
    const-string v0, "interceptOnCreate bars redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 386
    :goto_0
    return v1

    .line 388
    :cond_3
    if-lez v0, :cond_4

    .line 389
    return v3

    .line 391
    :cond_4
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_5

    .line 392
    const-string p0, "interceptOnCreate: redirect already attempted, staying on display=0"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 393
    return v3

    .line 395
    :cond_5
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->findWindowDisplayId(Landroid/content/Context;)I

    move-result v0

    .line 396
    if-gtz v0, :cond_6

    .line 397
    const-string p0, "interceptOnCreate: virtual display not ready, allowing display=0"

    invoke-static {v2, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 398
    return v3

    .line 400
    :cond_6
    invoke-static {v4}, Lcom/adayo/carplay/view/patch/WindowSurface;->rememberSurfaceId(Landroid/content/Intent;)V

    .line 401
    const-wide/16 v5, 0x0

    if-eqz v4, :cond_7

    const-string v7, "surfaceId"

    invoke-virtual {v4, v7, v5, v6}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v5

    .line 402
    :cond_7
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 403
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 405
    :try_start_1
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-static {p0, v4, v0, v1}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 406
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "interceptOnCreate display=0 -> display="

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string v0, " surfaceId="

    invoke-virtual {p0, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v5, v6}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v2, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 409
    goto :goto_1

    .line 407
    :catch_1
    move-exception p0

    .line 408
    const-string v0, "interceptOnCreate redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 410
    :goto_1
    return v1
.end method

.method public static keepBars(Landroid/app/Activity;)V
    .locals 1

    .line 299
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-nez v0, :cond_0

    return-void

    .line 300
    :cond_0
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    if-eqz v0, :cond_1

    return-void

    .line 301
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;

    move-result-object p0

    .line 302
    const/16 v0, 0x600

    invoke-virtual {p0, v0}, Landroid/view/Window;->clearFlags(I)V

    .line 304
    const v0, -0x7ffff800

    invoke-virtual {p0, v0}, Landroid/view/Window;->addFlags(I)V

    .line 306
    invoke-virtual {p0}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object p0

    const/4 v0, 0x0

    invoke-virtual {p0, v0}, Landroid/view/View;->setSystemUiVisibility(I)V

    .line 307
    const-string p0, "CPViewPatch"

    const-string v0, "keepBars"

    invoke-static {p0, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 308
    return-void
.end method

.method public static onSurfaceDestroyed(Lcom/adayo/carplay/view/ui/activity/MainActivity;Landroid/view/SurfaceHolder;)V
    .locals 3

    .line 163
    const-string v0, "CPViewPatch"

    sget-boolean v1, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseVideo:Z

    const/4 v2, 0x0

    if-eqz v1, :cond_0

    .line 164
    sput-boolean v2, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseVideo:Z

    .line 166
    const/4 p1, 0x0

    :try_start_0
    invoke-virtual {p0, p1}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setDecoderSurface(Landroid/view/Surface;)V

    .line 167
    const-string p0, "surface destroyed, release session"

    invoke-static {v0, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 170
    goto :goto_0

    .line 168
    :catch_0
    move-exception p0

    .line 169
    const-string p1, "release surface failed"

    invoke-static {v0, p1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 171
    :goto_0
    return-void

    .line 173
    :cond_0
    nop

    .line 174
    nop

    .line 175
    if-eqz p1, :cond_1

    .line 176
    invoke-interface {p1}, Landroid/view/SurfaceHolder;->getSurfaceFrame()Landroid/graphics/Rect;

    move-result-object p1

    .line 177
    if-eqz p1, :cond_1

    .line 178
    invoke-virtual {p1}, Landroid/graphics/Rect;->width()I

    move-result v2

    .line 179
    invoke-virtual {p1}, Landroid/graphics/Rect;->height()I

    move-result p1

    goto :goto_1

    .line 182
    :cond_1
    move p1, v2

    :goto_1
    invoke-static {p0, v2, p1}, Lcom/adayo/carplay/view/patch/WindowSurface;->parkDecoder(Lcom/adayo/carplay/view/ui/activity/MainActivity;II)V

    .line 183
    return-void
.end method

.method private static parkDecoder(Lcom/adayo/carplay/view/ui/activity/MainActivity;II)V
    .locals 0

    .line 186
    invoke-static {p0, p1, p2}, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface(Landroid/content/Context;II)Landroid/view/Surface;

    move-result-object p1

    .line 187
    const-string p2, "CPViewPatch"

    if-nez p1, :cond_0

    .line 188
    const-string p0, "standby surface missing"

    invoke-static {p2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 189
    return-void

    .line 192
    :cond_0
    :try_start_0
    invoke-virtual {p0, p1}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setDecoderSurface(Landroid/view/Surface;)V

    .line 193
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseRetired()V

    .line 194
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "parked decoder "

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    sget p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyWidth:I

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, "x"

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    sget p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHeight:I

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {p2, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 198
    goto :goto_0

    .line 195
    :catch_0
    move-exception p0

    .line 196
    const-string p1, "park decoder failed"

    invoke-static {p2, p1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 197
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->undoStandbySwap()V

    .line 199
    :goto_0
    return-void
.end method

.method private static releaseRetired()V
    .locals 4

    .line 258
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->STANDBY_LOCK:Ljava/lang/Object;

    monitor-enter v0

    .line 259
    :try_start_0
    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredSurface:Landroid/view/Surface;

    .line 260
    sget-object v2, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredReader:Landroid/media/ImageReader;

    .line 261
    const/4 v3, 0x0

    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredSurface:Landroid/view/Surface;

    .line 262
    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredReader:Landroid/media/ImageReader;

    .line 263
    monitor-exit v0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 264
    if-eqz v1, :cond_0

    invoke-virtual {v1}, Landroid/view/Surface;->release()V

    .line 265
    :cond_0
    if-eqz v2, :cond_1

    invoke-virtual {v2}, Landroid/media/ImageReader;->close()V

    .line 266
    :cond_1
    return-void

    .line 263
    :catchall_0
    move-exception v1

    :try_start_1
    monitor-exit v0
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    throw v1
.end method

.method private static releaseUi(Landroid/content/Context;)V
    .locals 3

    .line 138
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 139
    if-eqz v0, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_1

    .line 140
    const/4 v1, 0x1

    sput-boolean v1, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseVideo:Z

    .line 141
    instance-of v1, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v1, :cond_0

    .line 142
    move-object v1, v0

    check-cast v1, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    const/4 v2, 0x0

    invoke-virtual {v1, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 144
    :cond_0
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 146
    :cond_1
    new-instance v0, Landroid/content/Intent;

    const-string v1, "android.intent.action.MAIN"

    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 147
    const-string v1, "android.intent.category.HOME"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addCategory(Ljava/lang/String;)Landroid/content/Intent;

    .line 148
    const-string v1, "com.adayo.launcher"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 149
    const/high16 v1, 0x10000000

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 151
    :try_start_0
    invoke-virtual {p0, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 154
    goto :goto_0

    .line 152
    :catch_0
    move-exception p0

    .line 153
    const-string v0, "CPViewPatch"

    const-string v1, "home after acc off failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 155
    :goto_0
    return-void
.end method

.method private static rememberSurfaceId(Landroid/content/Intent;)V
    .locals 5

    .line 347
    if-nez p0, :cond_0

    return-void

    .line 348
    :cond_0
    const-string v0, "surfaceId"

    const-wide/16 v1, 0x0

    invoke-virtual {p0, v0, v1, v2}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v3

    .line 349
    cmp-long p0, v3, v1

    if-eqz p0, :cond_1

    sput-wide v3, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 350
    :cond_1
    return-void
.end method

.method public static resolveSurfaceId(J)J
    .locals 3

    .line 414
    const-wide/16 v0, 0x0

    cmp-long v2, p0, v0

    if-eqz v2, :cond_0

    .line 415
    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 416
    return-wide p0

    .line 418
    :cond_0
    sget-wide p0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 419
    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 420
    cmp-long v0, p0, v0

    if-eqz v0, :cond_1

    .line 421
    new-instance v0, Ljava/lang/StringBuilder;

    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V

    const-string v1, "resolveSurfaceId restored pending="

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0, p0, p1}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    const-string v1, "CPViewPatch"

    invoke-static {v1, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 423
    :cond_1
    return-wide p0
.end method

.method private static standbyHandler()Landroid/os/Handler;
    .locals 2

    .line 246
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHandler:Landroid/os/Handler;

    if-nez v0, :cond_0

    .line 247
    new-instance v0, Landroid/os/HandlerThread;

    const-string v1, "cp-standby"

    invoke-direct {v0, v1}, Landroid/os/HandlerThread;-><init>(Ljava/lang/String;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyThread:Landroid/os/HandlerThread;

    .line 248
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyThread:Landroid/os/HandlerThread;

    invoke-virtual {v0}, Landroid/os/HandlerThread;->start()V

    .line 249
    new-instance v0, Landroid/os/Handler;

    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyThread:Landroid/os/HandlerThread;

    invoke-virtual {v1}, Landroid/os/HandlerThread;->getLooper()Landroid/os/Looper;

    move-result-object v1

    invoke-direct {v0, v1}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHandler:Landroid/os/Handler;

    .line 251
    :cond_0
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHandler:Landroid/os/Handler;

    return-object v0
.end method

.method private static standbySurface(Landroid/content/Context;II)Landroid/view/Surface;
    .locals 3

    .line 202
    const/4 v0, 0x1

    if-le p1, v0, :cond_0

    if-gt p2, v0, :cond_2

    .line 203
    :cond_0
    nop

    .line 204
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result p0

    if-eqz p0, :cond_1

    const/16 p0, 0x360

    goto :goto_0

    :cond_1
    const/16 p0, 0x438

    :goto_0
    move p2, p0

    const/16 p1, 0x780

    .line 206
    :cond_2
    and-int/lit8 p0, p1, 0x1

    if-eqz p0, :cond_3

    add-int/lit8 p1, p1, 0x1

    .line 207
    :cond_3
    and-int/lit8 p0, p2, 0x1

    if-eqz p0, :cond_4

    add-int/lit8 p2, p2, 0x1

    .line 208
    :cond_4
    sget-object p0, Lcom/adayo/carplay/view/patch/WindowSurface;->STANDBY_LOCK:Ljava/lang/Object;

    monitor-enter p0

    .line 209
    :try_start_0
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    if-eqz v0, :cond_5

    sget v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyWidth:I

    if-ne v0, p1, :cond_5

    sget v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHeight:I

    if-ne v0, p2, :cond_5

    .line 210
    sget-object p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    monitor-exit p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-object p1

    .line 214
    :cond_5
    const/16 v0, 0x22

    const/4 v1, 0x3

    :try_start_1
    invoke-static {p1, p2, v0, v1}, Landroid/media/ImageReader;->newInstance(IIII)Landroid/media/ImageReader;

    move-result-object v0
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_0
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    .line 218
    nop

    .line 219
    :try_start_2
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHandler()Landroid/os/Handler;

    move-result-object v1

    .line 220
    new-instance v2, Lcom/adayo/carplay/view/patch/WindowSurface$4;

    invoke-direct {v2}, Lcom/adayo/carplay/view/patch/WindowSurface$4;-><init>()V

    invoke-virtual {v0, v2, v1}, Landroid/media/ImageReader;->setOnImageAvailableListener(Landroid/media/ImageReader$OnImageAvailableListener;Landroid/os/Handler;)V

    .line 233
    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyReader:Landroid/media/ImageReader;

    sput-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredReader:Landroid/media/ImageReader;

    .line 234
    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    sput-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredSurface:Landroid/view/Surface;

    .line 235
    sget v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyWidth:I

    sput v1, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredWidth:I

    .line 236
    sget v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHeight:I

    sput v1, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredHeight:I

    .line 237
    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyReader:Landroid/media/ImageReader;

    .line 238
    invoke-virtual {v0}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;

    move-result-object v0

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    .line 239
    sput p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyWidth:I

    .line 240
    sput p2, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHeight:I

    .line 241
    sget-object p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    monitor-exit p0

    return-object p1

    .line 215
    :catch_0
    move-exception p1

    .line 216
    const-string p2, "CPViewPatch"

    const-string v0, "standby reader failed"

    invoke-static {p2, v0, p1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 217
    sget-object p1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    monitor-exit p0

    return-object p1

    .line 242
    :catchall_0
    move-exception p1

    monitor-exit p0
    :try_end_2
    .catchall {:try_start_2 .. :try_end_2} :catchall_0

    throw p1
.end method

.method public static startInWindow(Landroid/content/Context;Landroid/content/Intent;Ljava/util/Collection;)V
    .locals 7
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Landroid/content/Context;",
            "Landroid/content/Intent;",
            "Ljava/util/Collection<",
            "*>;)V"
        }
    .end annotation

    .line 427
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->watchAccOff(Landroid/content/Context;)V

    .line 428
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->uiSuppressed()Z

    move-result v0

    const-string v1, "CPViewPatch"

    if-eqz v0, :cond_0

    .line 429
    const-string p0, "startInWindow suppressed, acc off"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 430
    return-void

    .line 432
    :cond_0
    const-wide/16 v2, 0x0

    if-eqz p1, :cond_1

    const-string v0, "surfaceId"

    invoke-virtual {p1, v0, v2, v3}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v4

    goto :goto_0

    :cond_1
    move-wide v4, v2

    .line 433
    :goto_0
    cmp-long v0, v4, v2

    if-eqz v0, :cond_2

    .line 434
    sput-wide v4, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 436
    :cond_2
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v0

    const/4 v2, 0x0

    if-eqz v0, :cond_7

    .line 437
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object p2

    :goto_1
    invoke-interface {p2}, Ljava/util/Iterator;->hasNext()Z

    move-result v0

    if-eqz v0, :cond_6

    invoke-interface {p2}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v0

    .line 438
    check-cast v0, Landroid/app/Activity;

    .line 439
    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v3

    if-eqz v3, :cond_3

    goto :goto_1

    .line 440
    :cond_3
    invoke-virtual {v0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v3

    invoke-interface {v3}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v3

    invoke-virtual {v3}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-nez v3, :cond_4

    goto :goto_1

    .line 441
    :cond_4
    instance-of v3, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v3, :cond_5

    .line 442
    move-object v3, v0

    check-cast v3, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-virtual {v3, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 444
    :cond_5
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 445
    goto :goto_1

    .line 446
    :cond_6
    invoke-static {p0, p1, v2, v2}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 447
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "startInWindow main surfaceId="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v4, v5}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 448
    return-void

    .line 450
    :cond_7
    nop

    .line 451
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object v0

    :goto_2
    invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z

    move-result v3

    if-eqz v3, :cond_9

    invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v3

    .line 452
    check-cast v3, Landroid/app/Activity;

    .line 453
    invoke-virtual {v3}, Landroid/app/Activity;->isFinishing()Z

    move-result v6

    if-nez v6, :cond_8

    .line 454
    invoke-virtual {v3}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v3

    invoke-interface {v3}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v3

    invoke-virtual {v3}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    .line 455
    if-lez v3, :cond_8

    .line 456
    nop

    .line 457
    goto :goto_3

    .line 460
    :cond_8
    goto :goto_2

    .line 451
    :cond_9
    const/4 v3, -0x1

    .line 461
    :goto_3
    if-lez v3, :cond_a

    .line 462
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p2

    .line 463
    invoke-virtual {p2, v3}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 464
    invoke-virtual {p2}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p2

    invoke-virtual {p0, p1, p2}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 465
    goto :goto_5

    .line 466
    :cond_a
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object p2

    :goto_4
    invoke-interface {p2}, Ljava/util/Iterator;->hasNext()Z

    move-result v0

    if-eqz v0, :cond_d

    invoke-interface {p2}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v0

    .line 467
    check-cast v0, Landroid/app/Activity;

    .line 468
    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v3

    if-nez v3, :cond_c

    .line 469
    instance-of v3, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v3, :cond_b

    .line 470
    move-object v3, v0

    check-cast v3, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-virtual {v3, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 472
    :cond_b
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 474
    :cond_c
    goto :goto_4

    .line 475
    :cond_d
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->findWindowDisplayId(Landroid/content/Context;)I

    move-result v3

    .line 476
    if-lez v3, :cond_e

    .line 477
    const/4 p2, 0x1

    invoke-static {p0, p1, v3, p2}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 478
    goto :goto_5

    .line 480
    :cond_e
    new-instance p1, Landroid/content/Intent;

    const-string p2, "com.adayo.launcher.LAUNCH_APP"

    invoke-direct {p1, p2}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 481
    const-string p2, "com.adayo.launcher"

    invoke-virtual {p1, p2}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 482
    const-string p2, "app_pkg"

    const-string v0, "com.adayo.carplay.view"

    invoke-virtual {p1, p2, v0}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 483
    const-string p2, "app_cls"

    const-string v0, "com.adayo.carplay.view.ui.activity.MainActivity"

    invoke-virtual {p1, p2, v0}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 484
    const/high16 p2, 0x10000000

    invoke-virtual {p1, p2}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 485
    invoke-virtual {p0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V

    .line 486
    const/4 v3, -0x2

    .line 489
    :goto_5
    new-instance p0, Ljava/lang/StringBuilder;

    invoke-direct {p0}, Ljava/lang/StringBuilder;-><init>()V

    const-string p1, "startInWindow display="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p0

    const-string p1, " surfaceId="

    invoke-virtual {p0, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0, v4, v5}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 490
    return-void
.end method

.method private static startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    .locals 7

    .line 331
    new-instance v0, Landroid/content/Intent;

    if-eqz p1, :cond_0

    invoke-direct {v0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Intent;)V

    goto :goto_0

    :cond_0
    const-class p1, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-direct {v0, p0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Context;Ljava/lang/Class;)V

    .line 332
    :goto_0
    const-string p1, "com.adayo.carplay.view"

    const-string v1, "com.adayo.carplay.view.ui.activity.MainActivity"

    invoke-virtual {v0, p1, v1}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 333
    nop

    .line 334
    if-eqz p3, :cond_1

    const/high16 p1, 0x18000000

    goto :goto_1

    :cond_1
    const/high16 p1, 0x10000000

    .line 335
    :goto_1
    invoke-virtual {v0, p1}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    .line 336
    const-string p1, "com.adayo.carplay.view.patch.REDIRECTED"

    const/4 p3, 0x1

    invoke-virtual {v0, p1, p3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 337
    sget-wide v1, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 338
    const-wide/16 v3, 0x0

    cmp-long p1, v1, v3

    if-eqz p1, :cond_2

    const-string p1, "surfaceId"

    invoke-virtual {v0, p1, v3, v4}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v5

    cmp-long p3, v5, v3

    if-nez p3, :cond_2

    .line 339
    invoke-virtual {v0, p1, v1, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;J)Landroid/content/Intent;

    .line 341
    :cond_2
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p1

    .line 342
    invoke-virtual {p1, p2}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 343
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {p1}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p1

    invoke-virtual {p0, v0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 344
    return-void
.end method

.method private static suppressForGrace()V
    .locals 4

    .line 81
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    const-wide/16 v2, 0xbb8

    add-long/2addr v0, v2

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressUntilMs:J

    .line 82
    return-void
.end method

.method private static uiSuppressed()Z
    .locals 4

    .line 73
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    sget-wide v2, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressUntilMs:J

    cmp-long v0, v0, v2

    if-gez v0, :cond_0

    const/4 v0, 0x1

    goto :goto_0

    :cond_0
    const/4 v0, 0x0

    :goto_0
    return v0
.end method

.method private static undoStandbySwap()V
    .locals 4

    .line 272
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->STANDBY_LOCK:Ljava/lang/Object;

    monitor-enter v0

    .line 273
    :try_start_0
    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    .line 274
    sget-object v2, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyReader:Landroid/media/ImageReader;

    .line 275
    sget-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredSurface:Landroid/view/Surface;

    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface:Landroid/view/Surface;

    .line 276
    sget-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredReader:Landroid/media/ImageReader;

    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyReader:Landroid/media/ImageReader;

    .line 277
    sget v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredWidth:I

    sput v3, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyWidth:I

    .line 278
    sget v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredHeight:I

    sput v3, Lcom/adayo/carplay/view/patch/WindowSurface;->standbyHeight:I

    .line 279
    const/4 v3, 0x0

    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredSurface:Landroid/view/Surface;

    .line 280
    sput-object v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredReader:Landroid/media/ImageReader;

    .line 281
    const/4 v3, 0x0

    sput v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredWidth:I

    .line 282
    sput v3, Lcom/adayo/carplay/view/patch/WindowSurface;->retiredHeight:I

    .line 283
    monitor-exit v0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 284
    if-eqz v1, :cond_0

    invoke-virtual {v1}, Landroid/view/Surface;->release()V

    .line 285
    :cond_0
    if-eqz v2, :cond_1

    invoke-virtual {v2}, Landroid/media/ImageReader;->close()V

    .line 286
    :cond_1
    return-void

    .line 283
    :catchall_0
    move-exception v1

    :try_start_1
    monitor-exit v0
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    throw v1
.end method

.method private static watchAccOff(Landroid/content/Context;)V
    .locals 4

    .line 90
    sget-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->receiverRegistered:Z

    if-eqz v0, :cond_0

    return-void

    .line 91
    :cond_0
    const/4 v0, 0x1

    sput-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->receiverRegistered:Z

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
    new-instance v2, Lcom/adayo/carplay/view/patch/WindowSurface$1;

    invoke-direct {v2}, Lcom/adayo/carplay/view/patch/WindowSurface$1;-><init>()V

    .line 117
    new-instance v3, Lcom/adayo/carplay/view/patch/WindowSurface$2;

    invoke-direct {v3, p0, v2, v1}, Lcom/adayo/carplay/view/patch/WindowSurface$2;-><init>(Landroid/content/Context;Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)V

    .line 123
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;

    move-result-object p0

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v1

    if-ne p0, v1, :cond_1

    .line 124
    invoke-interface {v3}, Ljava/lang/Runnable;->run()V

    .line 125
    sput-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    goto :goto_0

    .line 127
    :cond_1
    new-instance p0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v0

    invoke-direct {p0, v0}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    new-instance v0, Lcom/adayo/carplay/view/patch/WindowSurface$3;

    invoke-direct {v0, v3}, Lcom/adayo/carplay/view/patch/WindowSurface$3;-><init>(Ljava/lang/Runnable;)V

    invoke-virtual {p0, v0}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z

    .line 135
    :goto_0
    return-void
.end method


# virtual methods
.method public mapTouch(Landroid/view/MotionEvent;)[I
    .locals 11

    .line 516
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getActionMasked()I

    move-result v0

    .line 517
    const/4 v1, 0x2

    new-array v2, v1, [I

    .line 518
    invoke-virtual {p0, v2}, Lcom/adayo/carplay/view/patch/WindowSurface;->getLocationInWindow([I)V

    .line 519
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getX()F

    move-result v3

    const/4 v4, 0x0

    aget v5, v2, v4

    int-to-float v5, v5

    sub-float/2addr v3, v5

    .line 520
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getY()F

    move-result v5

    const/4 v6, 0x1

    aget v2, v2, v6

    int-to-float v2, v2

    sub-float/2addr v5, v2

    .line 521
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getWidth()I

    move-result v2

    .line 522
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getHeight()I

    move-result v7

    .line 523
    const/4 v8, 0x0

    if-lez v2, :cond_a

    if-gtz v7, :cond_0

    goto/16 :goto_5

    .line 524
    :cond_0
    if-nez v0, :cond_2

    .line 525
    const/4 v9, 0x0

    cmpl-float v10, v3, v9

    if-ltz v10, :cond_1

    cmpl-float v9, v5, v9

    if-ltz v9, :cond_1

    int-to-float v9, v2

    cmpg-float v9, v3, v9

    if-gez v9, :cond_1

    int-to-float v9, v7

    cmpg-float v9, v5, v9

    if-gez v9, :cond_1

    move v9, v6

    goto :goto_0

    :cond_1
    move v9, v4

    :goto_0
    iput-boolean v9, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->tracking:Z

    .line 527
    :cond_2
    iget-boolean v9, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->tracking:Z

    if-nez v9, :cond_3

    return-object v8

    .line 528
    :cond_3
    nop

    .line 529
    nop

    .line 530
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getContext()Landroid/content/Context;

    move-result-object v9

    invoke-static {v9}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v9

    if-eqz v9, :cond_4

    .line 531
    const/16 v9, 0x360

    goto :goto_1

    .line 530
    :cond_4
    const/16 v9, 0x438

    .line 533
    :goto_1
    const/high16 v10, 0x44f00000    # 1920.0f

    mul-float/2addr v3, v10

    int-to-float v10, v2

    div-float/2addr v3, v10

    float-to-int v3, v3

    const/16 v10, 0x77f

    invoke-static {v10, v3}, Ljava/lang/Math;->min(II)I

    move-result v3

    invoke-static {v4, v3}, Ljava/lang/Math;->max(II)I

    move-result v3

    .line 534
    add-int/lit8 v10, v9, -0x1

    int-to-float v9, v9

    mul-float/2addr v5, v9

    int-to-float v9, v7

    div-float/2addr v5, v9

    float-to-int v5, v5

    invoke-static {v10, v5}, Ljava/lang/Math;->min(II)I

    move-result v5

    invoke-static {v4, v5}, Ljava/lang/Math;->max(II)I

    move-result v5

    .line 536
    if-eq v0, v6, :cond_8

    const/4 v9, 0x3

    if-ne v0, v9, :cond_5

    goto :goto_3

    .line 539
    :cond_5
    if-eqz v0, :cond_7

    if-ne v0, v1, :cond_6

    goto :goto_2

    .line 542
    :cond_6
    return-object v8

    .line 540
    :cond_7
    :goto_2
    move v4, v6

    goto :goto_4

    .line 537
    :cond_8
    :goto_3
    iput-boolean v4, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->tracking:Z

    .line 538
    nop

    .line 544
    :goto_4
    if-ne v0, v1, :cond_9

    iget v1, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastX:I

    if-ne v3, v1, :cond_9

    iget v1, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastY:I

    if-ne v5, v1, :cond_9

    return-object v8

    .line 545
    :cond_9
    iput v3, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastX:I

    .line 546
    iput v5, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastY:I

    .line 547
    new-instance v1, Ljava/lang/StringBuilder;

    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v6, "action="

    invoke-virtual {v1, v6}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v1

    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v0

    const-string v1, " local="

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {p1}, Landroid/view/MotionEvent;->getX()F

    move-result v1

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object v0

    const-string v1, ","

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {p1}, Landroid/view/MotionEvent;->getY()F

    move-result p1

    invoke-virtual {v0, p1}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string v0, " video="

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    .line 548
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getLeft()I

    move-result v0

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getTop()I

    move-result v0

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v7}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string v0, " mapped="

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v5}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string v0, " pressed="

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v4}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    .line 547
    const-string v0, "CPViewPatch"

    invoke-static {v0, p1}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 550
    filled-new-array {v4, v3, v5}, [I

    move-result-object p1

    return-object p1

    .line 523
    :cond_a
    :goto_5
    return-object v8
.end method

.method protected onMeasure(II)V
    .locals 6

    .line 498
    invoke-static {p1}, Landroid/view/View$MeasureSpec;->getSize(I)I

    move-result v0

    .line 499
    invoke-static {p2}, Landroid/view/View$MeasureSpec;->getSize(I)I

    move-result v1

    .line 500
    if-lez v0, :cond_4

    if-gtz v1, :cond_0

    goto :goto_2

    .line 504
    :cond_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getContext()Landroid/content/Context;

    move-result-object p1

    invoke-static {p1}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result p1

    if-nez p1, :cond_2

    .line 505
    int-to-long p1, v0

    const-wide/16 v2, 0x438

    mul-long/2addr p1, v2

    int-to-long v2, v1

    const-wide/16 v4, 0x780

    mul-long/2addr v2, v4

    cmp-long p1, p1, v2

    if-lez p1, :cond_1

    .line 506
    mul-int/lit16 p1, v1, 0x780

    div-int/lit16 v0, p1, 0x438

    goto :goto_0

    .line 508
    :cond_1
    mul-int/lit16 p1, v0, 0x438

    div-int/lit16 v1, p1, 0x780

    .line 511
    :cond_2
    :goto_0
    invoke-virtual {p0, v0, v1}, Lcom/adayo/carplay/view/patch/WindowSurface;->setMeasuredDimension(II)V

    .line 512
    new-instance p1, Ljava/lang/StringBuilder;

    invoke-direct {p1}, Ljava/lang/StringBuilder;-><init>()V

    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getContext()Landroid/content/Context;

    move-result-object p2

    invoke-static {p2}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result p2

    if-eqz p2, :cond_3

    const-string p2, "fill="

    goto :goto_1

    :cond_3
    const-string p2, "fit16x9="

    :goto_1
    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    const-string p2, "x"

    invoke-virtual {p1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object p1

    invoke-virtual {p1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    const-string p2, "CPViewPatch"

    invoke-static {p2, p1}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 513
    return-void

    .line 501
    :cond_4
    :goto_2
    invoke-super {p0, p1, p2}, Landroid/view/SurfaceView;->onMeasure(II)V

    .line 502
    return-void
.end method
