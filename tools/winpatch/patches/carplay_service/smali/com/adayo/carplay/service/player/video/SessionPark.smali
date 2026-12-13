.class public final Lcom/adayo/carplay/service/player/video/SessionPark;
.super Ljava/lang/Object;
.source "SessionPark.java"


# static fields
.field private static final FALLBACK_HEIGHT:I = 0x438

.field private static final FALLBACK_WIDTH:I = 0x780

.field private static final TAG:Ljava/lang/String; = "CPSessionPark"

.field private static handler:Landroid/os/Handler;

.field private static height:I

.field private static reader:Landroid/media/ImageReader;

.field private static surface:Landroid/view/Surface;

.field private static thread:Landroid/os/HandlerThread;

.field private static width:I


# direct methods
.method private constructor <init>()V
    .locals 0

    .line 28
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method public static attach(Lcom/adayo/carplay/service/player/video/VideoPlayer;Landroid/view/Surface;)V
    .locals 3

    .line 66
    const-string v0, "CPSessionPark"

    if-nez p0, :cond_0

    return-void

    .line 68
    :cond_0
    :try_start_0
    invoke-virtual {p0}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->unInit()V
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 71
    goto :goto_0

    .line 69
    :catch_0
    move-exception v1

    .line 70
    const-string v2, "unInit before attach"

    invoke-static {v0, v2, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 73
    :goto_0
    :try_start_1
    invoke-virtual {p0, p1}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->setDecoderSurface(Landroid/view/Surface;)V

    .line 74
    const-string p0, "attach reinit"

    invoke-static {v0, p0}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 77
    goto :goto_1

    .line 75
    :catch_1
    move-exception p0

    .line 76
    const-string p1, "attach failed"

    invoke-static {v0, p1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 78
    :goto_1
    return-void
.end method

.method public static park(Lcom/adayo/carplay/service/player/video/VideoPlayer;)Landroid/view/Surface;
    .locals 6

    .line 31
    nop

    .line 32
    nop

    .line 33
    const/16 v0, 0x780

    const/16 v1, 0x438

    if-eqz p0, :cond_1

    .line 34
    invoke-virtual {p0}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->getWidth()I

    move-result v2

    const/4 v3, 0x2

    if-lt v2, v3, :cond_0

    invoke-virtual {p0}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->getWidth()I

    move-result v0

    .line 35
    :cond_0
    invoke-virtual {p0}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->getHeight()I

    move-result v2

    if-lt v2, v3, :cond_1

    invoke-virtual {p0}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->getHeight()I

    move-result v1

    .line 37
    :cond_1
    and-int/lit8 v2, v0, 0x1

    if-eqz v2, :cond_2

    add-int/lit8 v0, v0, 0x1

    .line 38
    :cond_2
    and-int/lit8 v2, v1, 0x1

    if-eqz v2, :cond_3

    add-int/lit8 v1, v1, 0x1

    .line 39
    :cond_3
    invoke-static {v0, v1}, Lcom/adayo/carplay/service/player/video/SessionPark;->standby(II)Landroid/view/Surface;

    move-result-object v2

    .line 40
    const-string v3, "CPSessionPark"

    if-eqz v2, :cond_6

    if-nez p0, :cond_4

    goto :goto_2

    .line 44
    :cond_4
    iget-object v4, p0, Lcom/adayo/carplay/service/player/video/VideoPlayer;->video_decoder:Landroid/media/MediaCodec;

    .line 45
    if-eqz v4, :cond_5

    .line 47
    :try_start_0
    invoke-virtual {v4, v2}, Landroid/media/MediaCodec;->setOutputSurface(Landroid/view/Surface;)V

    .line 48
    new-instance v4, Ljava/lang/StringBuilder;

    invoke-direct {v4}, Ljava/lang/StringBuilder;-><init>()V

    const-string v5, "setOutputSurface "

    invoke-virtual {v4, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v4

    invoke-virtual {v4, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v0

    const-string v4, "x"

    invoke-virtual {v0, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v3, v0}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0

    .line 51
    goto :goto_0

    .line 49
    :catch_0
    move-exception v0

    .line 50
    const-string v1, "setOutputSurface failed"

    invoke-static {v3, v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 54
    :cond_5
    :goto_0
    :try_start_1
    invoke-virtual {p0, v2}, Lcom/adayo/carplay/service/player/video/VideoPlayer;->setDecoderSurface(Landroid/view/Surface;)V
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_1

    .line 57
    goto :goto_1

    .line 55
    :catch_1
    move-exception p0

    .line 56
    const-string v0, "setDecoderSurface failed"

    invoke-static {v3, v0, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 58
    :goto_1
    return-object v2

    .line 41
    :cond_6
    :goto_2
    const-string p0, "no standby surface"

    invoke-static {v3, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I

    .line 42
    return-object v2
.end method

.method private static declared-synchronized standby(II)Landroid/view/Surface;
    .locals 4

    const-class v0, Lcom/adayo/carplay/service/player/video/SessionPark;

    monitor-enter v0

    .line 81
    :try_start_0
    sget-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;

    if-eqz v1, :cond_0

    sget v1, Lcom/adayo/carplay/service/player/video/SessionPark;->width:I

    if-ne v1, p0, :cond_0

    sget v1, Lcom/adayo/carplay/service/player/video/SessionPark;->height:I

    if-ne v1, p1, :cond_0

    sget-object p0, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    monitor-exit v0

    return-object p0

    .line 83
    :cond_0
    :try_start_1
    sget-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->thread:Landroid/os/HandlerThread;

    if-nez v1, :cond_1

    .line 84
    new-instance v1, Landroid/os/HandlerThread;

    const-string v2, "cp-session-park"

    invoke-direct {v1, v2}, Landroid/os/HandlerThread;-><init>(Ljava/lang/String;)V

    sput-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->thread:Landroid/os/HandlerThread;

    .line 85
    sget-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->thread:Landroid/os/HandlerThread;

    invoke-virtual {v1}, Landroid/os/HandlerThread;->start()V

    .line 86
    new-instance v1, Landroid/os/Handler;

    sget-object v2, Lcom/adayo/carplay/service/player/video/SessionPark;->thread:Landroid/os/HandlerThread;

    invoke-virtual {v2}, Landroid/os/HandlerThread;->getLooper()Landroid/os/Looper;

    move-result-object v2

    invoke-direct {v1, v2}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    sput-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->handler:Landroid/os/Handler;

    .line 88
    :cond_1
    const/16 v1, 0x22

    const/4 v2, 0x4

    invoke-static {p0, p1, v1, v2}, Landroid/media/ImageReader;->newInstance(IIII)Landroid/media/ImageReader;

    move-result-object v1

    .line 89
    new-instance v2, Lcom/adayo/carplay/service/player/video/SessionPark$1;

    invoke-direct {v2}, Lcom/adayo/carplay/service/player/video/SessionPark$1;-><init>()V

    sget-object v3, Lcom/adayo/carplay/service/player/video/SessionPark;->handler:Landroid/os/Handler;

    invoke-virtual {v1, v2, v3}, Landroid/media/ImageReader;->setOnImageAvailableListener(Landroid/media/ImageReader$OnImageAvailableListener;Landroid/os/Handler;)V

    .line 101
    sget-object v2, Lcom/adayo/carplay/service/player/video/SessionPark;->reader:Landroid/media/ImageReader;

    .line 102
    sget-object v3, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;

    .line 103
    sput-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->reader:Landroid/media/ImageReader;

    .line 104
    invoke-virtual {v1}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;

    move-result-object v1

    sput-object v1, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;

    .line 105
    sput p0, Lcom/adayo/carplay/service/player/video/SessionPark;->width:I

    .line 106
    sput p1, Lcom/adayo/carplay/service/player/video/SessionPark;->height:I

    .line 107
    if-eqz v3, :cond_2

    invoke-virtual {v3}, Landroid/view/Surface;->release()V

    .line 108
    :cond_2
    if-eqz v2, :cond_3

    invoke-virtual {v2}, Landroid/media/ImageReader;->close()V

    .line 109
    :cond_3
    sget-object p0, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;
    :try_end_1
    .catch Ljava/lang/RuntimeException; {:try_start_1 .. :try_end_1} :catch_0
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    monitor-exit v0

    return-object p0

    .line 110
    :catch_0
    move-exception p0

    .line 111
    :try_start_2
    const-string p1, "CPSessionPark"

    const-string v1, "standby failed"

    invoke-static {p1, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 112
    sget-object p0, Lcom/adayo/carplay/service/player/video/SessionPark;->surface:Landroid/view/Surface;
    :try_end_2
    .catchall {:try_start_2 .. :try_end_2} :catchall_0

    monitor-exit v0

    return-object p0

    .line 80
    :catchall_0
    move-exception p0

    :try_start_3
    monitor-exit v0
    :try_end_3
    .catchall {:try_start_3 .. :try_end_3} :catchall_0

    throw p0
.end method
