.class Lcom/adayo/carplay/service/player/video/SessionPark$1;
.super Ljava/lang/Object;
.source "SessionPark.java"

# interfaces
.implements Landroid/media/ImageReader$OnImageAvailableListener;


# annotations
.annotation system Ldalvik/annotation/EnclosingMethod;
    value = Lcom/adayo/carplay/service/player/video/SessionPark;->standby(II)Landroid/view/Surface;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# direct methods
.method constructor <init>()V
    .locals 0

    .line 89
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public onImageAvailable(Landroid/media/ImageReader;)V
    .locals 0

    .line 92
    nop

    .line 94
    :try_start_0
    invoke-virtual {p1}, Landroid/media/ImageReader;->acquireLatestImage()Landroid/media/Image;

    move-result-object p1
    :try_end_0
    .catch Ljava/lang/RuntimeException; {:try_start_0 .. :try_end_0} :catch_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 97
    if-eqz p1, :cond_0

    invoke-virtual {p1}, Landroid/media/Image;->close()V

    goto :goto_0

    :catchall_0
    move-exception p1

    .line 98
    throw p1

    .line 95
    :catch_0
    move-exception p1

    .line 97
    nop

    .line 99
    :cond_0
    :goto_0
    return-void
.end method
