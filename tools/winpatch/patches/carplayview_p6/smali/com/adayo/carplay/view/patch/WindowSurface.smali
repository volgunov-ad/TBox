.class public final Lcom/adayo/carplay/view/patch/WindowSurface;
.super Landroid/view/SurfaceView;
.source "WindowSurface.java"


# static fields
.field private static final ACC_OFF:Ljava/lang/String; = "com.device.accoff"

.field private static final ACC_ON:Ljava/lang/String; = "com.device.accon"

.field private static final ATTACH_AGAIN:Ljava/lang/Runnable;

.field private static final ATTACH_GAP_MS:J = 0x190L

.field private static final ATTACH_HANDLER:Landroid/os/Handler;

.field private static final ATTACH_TRIES:I = 0x14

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

.field private static final SUPPRESS_MS:J = 0xbb8L

.field private static volatile accWatchReady:Z

.field private static attachLeft:I

.field private static attachSurface:Landroid/view/Surface;

.field private static attachTarget:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Lcom/adayo/carplay/view/ui/activity/MainActivity;",
            ">;"
        }
    .end annotation
.end field

.field private static volatile pendingSurfaceId:J

.field private static receiverRegistered:Z

.field private static volatile shown:Ljava/lang/ref/WeakReference;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/ref/WeakReference<",
            "Landroid/app/Activity;",
            ">;"
        }
    .end annotation
.end field

.field private static volatile suppressUntilMs:J


# instance fields
.field private lastX:I

.field private lastY:I

.field private tracking:Z


# direct methods
.method static constructor <clinit>()V
    .locals 3

    .line 33
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 40
    new-instance v0, Ljava/lang/ref/WeakReference;

    const/4 v1, 0x0

    invoke-direct {v0, v1}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->NONE:Ljava/lang/ref/WeakReference;

    .line 41
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->NONE:Ljava/lang/ref/WeakReference;

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    .line 49
    new-instance v0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v2

    invoke-direct {v0, v2}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_HANDLER:Landroid/os/Handler;

    .line 50
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, v1}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachTarget:Ljava/lang/ref/WeakReference;

    .line 53
    new-instance v0, Lcom/adayo/carplay/view/patch/WindowSurface$1;

    invoke-direct {v0}, Lcom/adayo/carplay/view/patch/WindowSurface$1;-><init>()V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_AGAIN:Ljava/lang/Runnable;

    return-void
.end method

.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .locals 0

    .line 198
    invoke-direct {p0, p1, p2}, Landroid/view/SurfaceView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V

    .line 199
    return-void
.end method

.method static synthetic access$000()Ljava/lang/ref/WeakReference;
    .locals 1

    .line 29
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachTarget:Ljava/lang/ref/WeakReference;

    return-object v0
.end method

.method static synthetic access$100()Landroid/view/Surface;
    .locals 1

    .line 29
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachSurface:Landroid/view/Surface;

    return-object v0
.end method

.method static synthetic access$200()I
    .locals 1

    .line 29
    sget v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    return v0
.end method

.method static synthetic access$202(I)I
    .locals 0

    .line 29
    sput p0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    return p0
.end method

.method static synthetic access$210()I
    .locals 2

    .line 29
    sget v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    add-int/lit8 v1, v0, -0x1

    sput v1, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    return v0
.end method

.method static synthetic access$300()Landroid/os/Handler;
    .locals 1

    .line 29
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_HANDLER:Landroid/os/Handler;

    return-object v0
.end method

.method static synthetic access$400()Z
    .locals 1

    .line 29
    sget-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    return v0
.end method

.method static synthetic access$402(Z)Z
    .locals 0

    .line 29
    sput-boolean p0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    return p0
.end method

.method static synthetic access$500()V
    .locals 0

    .line 29
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->allowUi()V

    return-void
.end method

.method static synthetic access$600()V
    .locals 0

    .line 29
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressForGrace()V

    return-void
.end method

.method static synthetic access$700(Landroid/content/Context;)V
    .locals 0

    .line 29
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->releaseUi(Landroid/content/Context;)V

    return-void
.end method

.method private static allowUi()V
    .locals 2

    .line 92
    const-wide/16 v0, 0x0

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressUntilMs:J

    .line 93
    return-void
.end method

.method private static alreadyRedirected(Landroid/app/Activity;)Z
    .locals 2

    .line 236
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;

    move-result-object p0

    .line 237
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

    .line 173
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

    .line 174
    :catch_0
    move-exception p0

    .line 175
    const-string v0, "CPViewPatch"

    const-string v1, "layout read failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 176
    const/4 p0, 0x0

    return p0
.end method

.method private static findWindowDisplayId(Landroid/content/Context;)I
    .locals 5

    .line 202
    const-string v0, "display"

    invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Landroid/hardware/display/DisplayManager;

    .line 203
    if-eqz p0, :cond_1

    .line 204
    invoke-virtual {p0}, Landroid/hardware/display/DisplayManager;->getDisplays()[Landroid/view/Display;

    move-result-object p0

    array-length v0, p0

    const/4 v1, 0x0

    :goto_0
    if-ge v1, v0, :cond_1

    aget-object v2, p0, v1

    .line 205
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-lez v3, :cond_0

    invoke-virtual {v2}, Landroid/view/Display;->getName()Ljava/lang/String;

    move-result-object v3

    const-string v4, "ActivityViewVirtualDisplay@"

    invoke-virtual {v3, v4}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v3

    if-eqz v3, :cond_0

    .line 206
    invoke-virtual {v2}, Landroid/view/Display;->getDisplayId()I

    move-result p0

    return p0

    .line 204
    :cond_0
    add-int/lit8 v1, v1, 0x1

    goto :goto_0

    .line 210
    :cond_1
    const/4 p0, -0x1

    return p0
.end method

.method public static forgetSurface()V
    .locals 2

    .line 82
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_HANDLER:Landroid/os/Handler;

    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_AGAIN:Ljava/lang/Runnable;

    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V

    .line 83
    const/4 v0, 0x0

    sput v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    .line 84
    const/4 v0, 0x0

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachSurface:Landroid/view/Surface;

    .line 85
    return-void
.end method

.method public static interceptOnCreate(Lcom/adayo/carplay/view/ui/activity/MainActivity;)Z
    .locals 8

    .line 241
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->watchAccOff(Landroid/content/Context;)V

    .line 242
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, p0}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    .line 243
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->uiSuppressed()Z

    move-result v0

    const/4 v1, 0x1

    const-string v2, "CPViewPatch"

    const/4 v3, 0x0

    if-eqz v0, :cond_0

    .line 244
    const-string v0, "interceptOnCreate suppressed, acc off"

    invoke-static {v2, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 245
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 246
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 247
    return v1

    .line 249
    :cond_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    .line 250
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getIntent()Landroid/content/Intent;

    move-result-object v4

    .line 251
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v5

    if-eqz v5, :cond_3

    .line 252
    if-nez v0, :cond_1

    .line 253
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->keepBars(Landroid/app/Activity;)V

    .line 254
    return v3

    .line 256
    :cond_1
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v5

    if-eqz v5, :cond_2

    .line 257
    const-string p0, "interceptOnCreate: bars redirect did not reach the main display"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 258
    return v3

    .line 260
    :cond_2
    invoke-static {v4}, Lcom/adayo/carplay/view/patch/WindowSurface;->rememberSurfaceId(Landroid/content/Intent;)V

    .line 261
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 262
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 264
    :try_start_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-static {p0, v4, v3, v3}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 265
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

    .line 268
    goto :goto_0

    .line 266
    :catch_0
    move-exception p0

    .line 267
    const-string v0, "interceptOnCreate bars redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 269
    :goto_0
    return v1

    .line 271
    :cond_3
    if-lez v0, :cond_4

    .line 272
    return v3

    .line 274
    :cond_4
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->alreadyRedirected(Landroid/app/Activity;)Z

    move-result v0

    if-eqz v0, :cond_5

    .line 275
    const-string p0, "interceptOnCreate: redirect already attempted, staying on display=0"

    invoke-static {v2, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 276
    return v3

    .line 278
    :cond_5
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->findWindowDisplayId(Landroid/content/Context;)I

    move-result v0

    .line 279
    if-gtz v0, :cond_6

    .line 280
    const-string p0, "interceptOnCreate: virtual display not ready, allowing display=0"

    invoke-static {v2, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    .line 281
    return v3

    .line 283
    :cond_6
    invoke-static {v4}, Lcom/adayo/carplay/view/patch/WindowSurface;->rememberSurfaceId(Landroid/content/Intent;)V

    .line 284
    const-wide/16 v5, 0x0

    if-eqz v4, :cond_7

    const-string v7, "surfaceId"

    invoke-virtual {v4, v7, v5, v6}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v5

    .line 285
    :cond_7
    invoke-virtual {p0, v3}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 286
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->finish()V

    .line 288
    :try_start_1
    invoke-virtual {p0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-static {p0, v4, v0, v1}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 289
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

    .line 292
    goto :goto_1

    .line 290
    :catch_1
    move-exception p0

    .line 291
    const-string v0, "interceptOnCreate redirect failed"

    invoke-static {v2, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 293
    :goto_1
    return v1
.end method

.method public static keepBars(Landroid/app/Activity;)V
    .locals 1

    .line 182
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v0

    if-nez v0, :cond_0

    return-void

    .line 183
    :cond_0
    invoke-virtual {p0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v0

    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v0

    invoke-virtual {v0}, Landroid/view/Display;->getDisplayId()I

    move-result v0

    if-eqz v0, :cond_1

    return-void

    .line 184
    :cond_1
    invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;

    move-result-object p0

    .line 185
    const/16 v0, 0x600

    invoke-virtual {p0, v0}, Landroid/view/Window;->clearFlags(I)V

    .line 187
    const v0, -0x7ffff800

    invoke-virtual {p0, v0}, Landroid/view/Window;->addFlags(I)V

    .line 189
    invoke-virtual {p0}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object p0

    const/4 v0, 0x0

    invoke-virtual {p0, v0}, Landroid/view/View;->setSystemUiVisibility(I)V

    .line 190
    const-string p0, "CPViewPatch"

    const-string v0, "keepBars"

    invoke-static {p0, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 191
    return-void
.end method

.method private static releaseUi(Landroid/content/Context;)V
    .locals 3

    .line 153
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->shown:Ljava/lang/ref/WeakReference;

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/app/Activity;

    .line 154
    instance-of v1, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v1, :cond_0

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_0

    .line 155
    move-object v1, v0

    check-cast v1, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    const/4 v2, 0x0

    invoke-virtual {v1, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 157
    :cond_0
    if-eqz v0, :cond_1

    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v1

    if-nez v1, :cond_1

    .line 158
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 160
    :cond_1
    new-instance v0, Landroid/content/Intent;

    const-string v1, "android.intent.action.MAIN"

    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 161
    const-string v1, "android.intent.category.HOME"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addCategory(Ljava/lang/String;)Landroid/content/Intent;

    .line 162
    const-string v1, "com.adayo.launcher"

    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 163
    const/high16 v1, 0x10000000

    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 165
    :try_start_0
    invoke-virtual {p0, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 168
    goto :goto_0

    .line 166
    :catch_0
    move-exception p0

    .line 167
    const-string v0, "CPViewPatch"

    const-string v1, "home after acc off failed"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 169
    :goto_0
    return-void
.end method

.method private static rememberSurfaceId(Landroid/content/Intent;)V
    .locals 5

    .line 230
    if-nez p0, :cond_0

    return-void

    .line 231
    :cond_0
    const-string v0, "surfaceId"

    const-wide/16 v1, 0x0

    invoke-virtual {p0, v0, v1, v2}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v3

    .line 232
    cmp-long p0, v3, v1

    if-eqz p0, :cond_1

    sput-wide v3, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 233
    :cond_1
    return-void
.end method

.method public static resolveSurfaceId(J)J
    .locals 3

    .line 297
    const-wide/16 v0, 0x0

    cmp-long v2, p0, v0

    if-eqz v2, :cond_0

    .line 298
    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 299
    return-wide p0

    .line 301
    :cond_0
    sget-wide p0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 302
    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 303
    cmp-long v0, p0, v0

    if-eqz v0, :cond_1

    .line 304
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

    .line 306
    :cond_1
    return-wide p0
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

    .line 310
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->watchAccOff(Landroid/content/Context;)V

    .line 311
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->uiSuppressed()Z

    move-result v0

    const-string v1, "CPViewPatch"

    if-eqz v0, :cond_0

    .line 312
    const-string p0, "startInWindow suppressed, acc off"

    invoke-static {v1, p0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 313
    return-void

    .line 315
    :cond_0
    const-wide/16 v2, 0x0

    if-eqz p1, :cond_1

    const-string v0, "surfaceId"

    invoke-virtual {p1, v0, v2, v3}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v4

    goto :goto_0

    :cond_1
    move-wide v4, v2

    .line 316
    :goto_0
    cmp-long v0, v4, v2

    if-eqz v0, :cond_2

    .line 317
    sput-wide v4, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 319
    :cond_2
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v0

    const/4 v2, 0x0

    if-eqz v0, :cond_7

    .line 320
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object p2

    :goto_1
    invoke-interface {p2}, Ljava/util/Iterator;->hasNext()Z

    move-result v0

    if-eqz v0, :cond_6

    invoke-interface {p2}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v0

    .line 321
    check-cast v0, Landroid/app/Activity;

    .line 322
    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v3

    if-eqz v3, :cond_3

    goto :goto_1

    .line 323
    :cond_3
    invoke-virtual {v0}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v3

    invoke-interface {v3}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v3

    invoke-virtual {v3}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    if-nez v3, :cond_4

    goto :goto_1

    .line 324
    :cond_4
    instance-of v3, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v3, :cond_5

    .line 325
    move-object v3, v0

    check-cast v3, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-virtual {v3, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 327
    :cond_5
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 328
    goto :goto_1

    .line 329
    :cond_6
    invoke-static {p0, p1, v2, v2}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 330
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

    .line 331
    return-void

    .line 333
    :cond_7
    nop

    .line 334
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object v0

    :goto_2
    invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z

    move-result v3

    if-eqz v3, :cond_9

    invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v3

    .line 335
    check-cast v3, Landroid/app/Activity;

    .line 336
    invoke-virtual {v3}, Landroid/app/Activity;->isFinishing()Z

    move-result v6

    if-nez v6, :cond_8

    .line 337
    invoke-virtual {v3}, Landroid/app/Activity;->getWindowManager()Landroid/view/WindowManager;

    move-result-object v3

    invoke-interface {v3}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;

    move-result-object v3

    invoke-virtual {v3}, Landroid/view/Display;->getDisplayId()I

    move-result v3

    .line 338
    if-lez v3, :cond_8

    .line 339
    nop

    .line 340
    goto :goto_3

    .line 343
    :cond_8
    goto :goto_2

    .line 334
    :cond_9
    const/4 v3, -0x1

    .line 344
    :goto_3
    if-lez v3, :cond_a

    .line 345
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p2

    .line 346
    invoke-virtual {p2, v3}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 347
    invoke-virtual {p2}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p2

    invoke-virtual {p0, p1, p2}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 348
    goto :goto_5

    .line 349
    :cond_a
    invoke-interface {p2}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object p2

    :goto_4
    invoke-interface {p2}, Ljava/util/Iterator;->hasNext()Z

    move-result v0

    if-eqz v0, :cond_d

    invoke-interface {p2}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v0

    .line 350
    check-cast v0, Landroid/app/Activity;

    .line 351
    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z

    move-result v3

    if-nez v3, :cond_c

    .line 352
    instance-of v3, v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    if-eqz v3, :cond_b

    .line 353
    move-object v3, v0

    check-cast v3, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-virtual {v3, v2}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->setNeedTake(Z)V

    .line 355
    :cond_b
    invoke-virtual {v0}, Landroid/app/Activity;->finish()V

    .line 357
    :cond_c
    goto :goto_4

    .line 358
    :cond_d
    invoke-static {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->findWindowDisplayId(Landroid/content/Context;)I

    move-result v3

    .line 359
    if-lez v3, :cond_e

    .line 360
    const/4 p2, 0x1

    invoke-static {p0, p1, v3, p2}, Lcom/adayo/carplay/view/patch/WindowSurface;->startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V

    .line 361
    goto :goto_5

    .line 363
    :cond_e
    new-instance p1, Landroid/content/Intent;

    const-string p2, "com.adayo.launcher.LAUNCH_APP"

    invoke-direct {p1, p2}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    .line 364
    const-string p2, "com.adayo.launcher"

    invoke-virtual {p1, p2}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;

    .line 365
    const-string p2, "app_pkg"

    const-string v0, "com.adayo.carplay.view"

    invoke-virtual {p1, p2, v0}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 366
    const-string p2, "app_cls"

    const-string v0, "com.adayo.carplay.view.ui.activity.MainActivity"

    invoke-virtual {p1, p2, v0}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 367
    const/high16 p2, 0x10000000

    invoke-virtual {p1, p2}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;

    .line 368
    invoke-virtual {p0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V

    .line 369
    const/4 v3, -0x2

    .line 372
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

    .line 373
    return-void
.end method

.method private static startOnDisplay(Landroid/content/Context;Landroid/content/Intent;IZ)V
    .locals 7

    .line 214
    new-instance v0, Landroid/content/Intent;

    if-eqz p1, :cond_0

    invoke-direct {v0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Intent;)V

    goto :goto_0

    :cond_0
    const-class p1, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-direct {v0, p0, p1}, Landroid/content/Intent;-><init>(Landroid/content/Context;Ljava/lang/Class;)V

    .line 215
    :goto_0
    const-string p1, "com.adayo.carplay.view"

    const-string v1, "com.adayo.carplay.view.ui.activity.MainActivity"

    invoke-virtual {v0, p1, v1}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    .line 216
    nop

    .line 217
    if-eqz p3, :cond_1

    const/high16 p1, 0x18000000

    goto :goto_1

    :cond_1
    const/high16 p1, 0x10000000

    .line 218
    :goto_1
    invoke-virtual {v0, p1}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    .line 219
    const-string p1, "com.adayo.carplay.view.patch.REDIRECTED"

    const/4 p3, 0x1

    invoke-virtual {v0, p1, p3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;

    .line 220
    sget-wide v1, Lcom/adayo/carplay/view/patch/WindowSurface;->pendingSurfaceId:J

    .line 221
    const-wide/16 v3, 0x0

    cmp-long p1, v1, v3

    if-eqz p1, :cond_2

    const-string p1, "surfaceId"

    invoke-virtual {v0, p1, v3, v4}, Landroid/content/Intent;->getLongExtra(Ljava/lang/String;J)J

    move-result-wide v5

    cmp-long p3, v5, v3

    if-nez p3, :cond_2

    .line 222
    invoke-virtual {v0, p1, v1, v2}, Landroid/content/Intent;->putExtra(Ljava/lang/String;J)Landroid/content/Intent;

    .line 224
    :cond_2
    invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;

    move-result-object p1

    .line 225
    invoke-virtual {p1, p2}, Landroid/app/ActivityOptions;->setLaunchDisplayId(I)Landroid/app/ActivityOptions;

    .line 226
    invoke-virtual {p0}, Landroid/content/Context;->getApplicationContext()Landroid/content/Context;

    move-result-object p0

    invoke-virtual {p1}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object p1

    invoke-virtual {p0, v0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V

    .line 227
    return-void
.end method

.method private static suppressForGrace()V
    .locals 4

    .line 96
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v0

    const-wide/16 v2, 0xbb8

    add-long/2addr v0, v2

    sput-wide v0, Lcom/adayo/carplay/view/patch/WindowSurface;->suppressUntilMs:J

    .line 97
    return-void
.end method

.method private static uiSuppressed()Z
    .locals 4

    .line 88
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

.method private static watchAccOff(Landroid/content/Context;)V
    .locals 4

    .line 105
    sget-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->receiverRegistered:Z

    if-eqz v0, :cond_0

    return-void

    .line 106
    :cond_0
    const/4 v0, 0x1

    sput-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->receiverRegistered:Z

    .line 107
    new-instance v1, Landroid/content/IntentFilter;

    invoke-direct {v1}, Landroid/content/IntentFilter;-><init>()V

    .line 108
    const-string v2, "com.device.accoff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 109
    const-string v2, "com.device.poweroff"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 110
    const-string v2, "com.device.accon"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 111
    const-string v2, "com.device.poweron"

    invoke-virtual {v1, v2}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V

    .line 112
    new-instance v2, Lcom/adayo/carplay/view/patch/WindowSurface$2;

    invoke-direct {v2}, Lcom/adayo/carplay/view/patch/WindowSurface$2;-><init>()V

    .line 132
    new-instance v3, Lcom/adayo/carplay/view/patch/WindowSurface$3;

    invoke-direct {v3, p0, v2, v1}, Lcom/adayo/carplay/view/patch/WindowSurface$3;-><init>(Landroid/content/Context;Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)V

    .line 138
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;

    move-result-object p0

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v1

    if-ne p0, v1, :cond_1

    .line 139
    invoke-interface {v3}, Ljava/lang/Runnable;->run()V

    .line 140
    sput-boolean v0, Lcom/adayo/carplay/view/patch/WindowSurface;->accWatchReady:Z

    goto :goto_0

    .line 142
    :cond_1
    new-instance p0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v0

    invoke-direct {p0, v0}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    new-instance v0, Lcom/adayo/carplay/view/patch/WindowSurface$4;

    invoke-direct {v0, v3}, Lcom/adayo/carplay/view/patch/WindowSurface$4;-><init>(Ljava/lang/Runnable;)V

    invoke-virtual {p0, v0}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z

    .line 150
    :goto_0
    return-void
.end method

.method public static watchSurface(Lcom/adayo/carplay/view/ui/activity/MainActivity;Landroid/view/Surface;)V
    .locals 2

    .line 74
    sget-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_HANDLER:Landroid/os/Handler;

    sget-object v1, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_AGAIN:Ljava/lang/Runnable;

    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V

    .line 75
    new-instance v0, Ljava/lang/ref/WeakReference;

    invoke-direct {v0, p0}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V

    sput-object v0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachTarget:Ljava/lang/ref/WeakReference;

    .line 76
    sput-object p1, Lcom/adayo/carplay/view/patch/WindowSurface;->attachSurface:Landroid/view/Surface;

    .line 77
    const/16 p0, 0x14

    sput p0, Lcom/adayo/carplay/view/patch/WindowSurface;->attachLeft:I

    .line 78
    sget-object p0, Lcom/adayo/carplay/view/patch/WindowSurface;->ATTACH_AGAIN:Ljava/lang/Runnable;

    invoke-interface {p0}, Ljava/lang/Runnable;->run()V

    .line 79
    return-void
.end method


# virtual methods
.method public mapTouch(Landroid/view/MotionEvent;)[I
    .locals 11

    .line 399
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getActionMasked()I

    move-result v0

    .line 400
    const/4 v1, 0x2

    new-array v2, v1, [I

    .line 401
    invoke-virtual {p0, v2}, Lcom/adayo/carplay/view/patch/WindowSurface;->getLocationInWindow([I)V

    .line 402
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getX()F

    move-result v3

    const/4 v4, 0x0

    aget v5, v2, v4

    int-to-float v5, v5

    sub-float/2addr v3, v5

    .line 403
    invoke-virtual {p1}, Landroid/view/MotionEvent;->getY()F

    move-result v5

    const/4 v6, 0x1

    aget v2, v2, v6

    int-to-float v2, v2

    sub-float/2addr v5, v2

    .line 404
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getWidth()I

    move-result v2

    .line 405
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getHeight()I

    move-result v7

    .line 406
    const/4 v8, 0x0

    if-lez v2, :cond_a

    if-gtz v7, :cond_0

    goto/16 :goto_5

    .line 407
    :cond_0
    if-nez v0, :cond_2

    .line 408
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

    .line 410
    :cond_2
    iget-boolean v9, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->tracking:Z

    if-nez v9, :cond_3

    return-object v8

    .line 411
    :cond_3
    nop

    .line 412
    nop

    .line 413
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getContext()Landroid/content/Context;

    move-result-object v9

    invoke-static {v9}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result v9

    if-eqz v9, :cond_4

    .line 414
    const/16 v9, 0x360

    goto :goto_1

    .line 413
    :cond_4
    const/16 v9, 0x438

    .line 416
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

    .line 417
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

    .line 419
    if-eq v0, v6, :cond_8

    const/4 v9, 0x3

    if-ne v0, v9, :cond_5

    goto :goto_3

    .line 422
    :cond_5
    if-eqz v0, :cond_7

    if-ne v0, v1, :cond_6

    goto :goto_2

    .line 425
    :cond_6
    return-object v8

    .line 423
    :cond_7
    :goto_2
    move v4, v6

    goto :goto_4

    .line 420
    :cond_8
    :goto_3
    iput-boolean v4, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->tracking:Z

    .line 421
    nop

    .line 427
    :goto_4
    if-ne v0, v1, :cond_9

    iget v1, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastX:I

    if-ne v3, v1, :cond_9

    iget v1, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastY:I

    if-ne v5, v1, :cond_9

    return-object v8

    .line 428
    :cond_9
    iput v3, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastX:I

    .line 429
    iput v5, p0, Lcom/adayo/carplay/view/patch/WindowSurface;->lastY:I

    .line 430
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

    .line 431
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

    .line 430
    const-string v0, "CPViewPatch"

    invoke-static {v0, p1}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 433
    filled-new-array {v4, v3, v5}, [I

    move-result-object p1

    return-object p1

    .line 406
    :cond_a
    :goto_5
    return-object v8
.end method

.method protected onMeasure(II)V
    .locals 6

    .line 381
    invoke-static {p1}, Landroid/view/View$MeasureSpec;->getSize(I)I

    move-result v0

    .line 382
    invoke-static {p2}, Landroid/view/View$MeasureSpec;->getSize(I)I

    move-result v1

    .line 383
    if-lez v0, :cond_4

    if-gtz v1, :cond_0

    goto :goto_2

    .line 387
    :cond_0
    invoke-virtual {p0}, Lcom/adayo/carplay/view/patch/WindowSurface;->getContext()Landroid/content/Context;

    move-result-object p1

    invoke-static {p1}, Lcom/adayo/carplay/view/patch/WindowSurface;->barsMode(Landroid/content/Context;)Z

    move-result p1

    if-nez p1, :cond_2

    .line 388
    int-to-long p1, v0

    const-wide/16 v2, 0x438

    mul-long/2addr p1, v2

    int-to-long v2, v1

    const-wide/16 v4, 0x780

    mul-long/2addr v2, v4

    cmp-long p1, p1, v2

    if-lez p1, :cond_1

    .line 389
    mul-int/lit16 p1, v1, 0x780

    div-int/lit16 v0, p1, 0x438

    goto :goto_0

    .line 391
    :cond_1
    mul-int/lit16 p1, v0, 0x438

    div-int/lit16 v1, p1, 0x780

    .line 394
    :cond_2
    :goto_0
    invoke-virtual {p0, v0, v1}, Lcom/adayo/carplay/view/patch/WindowSurface;->setMeasuredDimension(II)V

    .line 395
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

    .line 396
    return-void

    .line 384
    :cond_4
    :goto_2
    invoke-super {p0, p1, p2}, Landroid/view/SurfaceView;->onMeasure(II)V

    .line 385
    return-void
.end method
