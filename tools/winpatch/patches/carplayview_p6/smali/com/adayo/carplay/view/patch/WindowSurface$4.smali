.class Lcom/adayo/carplay/view/patch/WindowSurface$4;
.super Ljava/lang/Object;
.source "WindowSurface.java"

# interfaces
.implements Landroid/media/ImageReader$OnImageAvailableListener;


# annotations
.annotation system Ldalvik/annotation/EnclosingMethod;
    value = Lcom/adayo/carplay/view/patch/WindowSurface;->standbySurface(Landroid/content/Context;II)Landroid/view/Surface;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# direct methods
.method constructor <init>()V
    .locals 0

    .line 220
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public onImageAvailable(Landroid/media/ImageReader;)V
    .locals 2

    .line 223
    nop

    .line 225
    :try_start_0
    invoke-virtual {p1}, Landroid/media/ImageReader;->acquireLatestImage()Landroid/media/Image;

    move-result-object p1
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 229
    if-eqz p1, :cond_0

    invoke-virtual {p1}, Landroid/media/Image;->close()V

    goto :goto_0

    :catchall_0
    move-exception p1

    goto :goto_1

    .line 226
    :catch_0
    move-exception p1

    .line 227
    :try_start_1
    const-string v0, "CPViewPatch"

    const-string v1, "standby frame"

    invoke-static {v0, v1, p1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    .line 229
    nop

    .line 231
    :cond_0
    :goto_0
    return-void

    .line 230
    :goto_1
    throw p1
.end method
