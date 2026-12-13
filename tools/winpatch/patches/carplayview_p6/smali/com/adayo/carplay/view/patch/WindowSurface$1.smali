.class Lcom/adayo/carplay/view/patch/WindowSurface$1;
.super Ljava/lang/Object;
.source "WindowSurface.java"

# interfaces
.implements Ljava/lang/Runnable;


# annotations
.annotation system Ldalvik/annotation/EnclosingClass;
    value = Lcom/adayo/carplay/view/patch/WindowSurface;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# direct methods
.method constructor <init>()V
    .locals 0

    .line 53
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public run()V
    .locals 3

    .line 56
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$000()Ljava/lang/ref/WeakReference;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/ref/WeakReference;->get()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Lcom/adayo/carplay/view/ui/activity/MainActivity;

    .line 57
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$100()Landroid/view/Surface;

    move-result-object v1

    .line 58
    if-eqz v0, :cond_3

    invoke-virtual {v0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->isDestroyed()Z

    move-result v2

    if-nez v2, :cond_3

    if-eqz v1, :cond_3

    invoke-virtual {v1}, Landroid/view/Surface;->isValid()Z

    move-result v2

    if-nez v2, :cond_0

    goto :goto_1

    .line 59
    :cond_0
    invoke-virtual {v0, v1}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->pushSurface(Landroid/view/Surface;)Z

    move-result v0

    const-string v1, "CPViewPatch"

    if-eqz v0, :cond_1

    .line 60
    const-string v0, "surface bound to session"

    invoke-static {v1, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 61
    const/4 v0, 0x0

    invoke-static {v0}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$202(I)I

    .line 62
    return-void

    .line 64
    :cond_1
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$210()I

    .line 65
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$200()I

    move-result v0

    if-lez v0, :cond_2

    .line 66
    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->access$300()Landroid/os/Handler;

    move-result-object v0

    const-wide/16 v1, 0x190

    invoke-virtual {v0, p0, v1, v2}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z

    goto :goto_0

    .line 68
    :cond_2
    const-string v0, "surface still without session"

    invoke-static {v1, v0}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I

    .line 70
    :goto_0
    return-void

    .line 58
    :cond_3
    :goto_1
    return-void
.end method
