.class Lcom/adayo/carplay/view/ui/activity/MainActivity$1;
.super Ljava/lang/Object;
.source "MainActivity.java"

# interfaces
.implements Landroid/view/SurfaceHolder$Callback;


# annotations
.annotation system Ldalvik/annotation/EnclosingClass;
    value = Lcom/adayo/carplay/view/ui/activity/MainActivity;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# instance fields
.field final synthetic this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;


# direct methods
.method constructor <init>(Lcom/adayo/carplay/view/ui/activity/MainActivity;)V
    .locals 0

    .line 36
    iput-object p1, p0, Lcom/adayo/carplay/view/ui/activity/MainActivity$1;->this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public surfaceChanged(Landroid/view/SurfaceHolder;III)V
    .locals 0

    const-string p1, "onSurfaceChanged"

    .line 46
    invoke-static {p1}, Lcom/adayo/utility/Logger;->i(Ljava/lang/String;)V

    return-void
.end method

.method public surfaceCreated(Landroid/view/SurfaceHolder;)V
    .locals 3

    const-string v0, "onSurfaceCreate"

    .line 40
    invoke-static {v0}, Lcom/adayo/utility/Logger;->i(Ljava/lang/String;)V

    .line 41
    iget-object v0, p0, Lcom/adayo/carplay/view/ui/activity/MainActivity$1;->this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-static {v0}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->access$100(Lcom/adayo/carplay/view/ui/activity/MainActivity;)Lcom/adayo/carplay/view/CarPlayApplication;

    move-result-object v0

    invoke-interface {p1}, Landroid/view/SurfaceHolder;->getSurface()Landroid/view/Surface;

    move-result-object p1

    iget-object v0, p0, Lcom/adayo/carplay/view/ui/activity/MainActivity$1;->this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-static {v0, p1}, Lcom/adayo/carplay/view/patch/WindowSurface;->watchSurface(Lcom/adayo/carplay/view/ui/activity/MainActivity;Landroid/view/Surface;)V

    return-void
.end method

.method public surfaceDestroyed(Landroid/view/SurfaceHolder;)V
    .locals 3

    const-string p1, "onSurfaceDestroyed"

    .line 51
    invoke-static {p1}, Lcom/adayo/utility/Logger;->i(Ljava/lang/String;)V

    invoke-static {}, Lcom/adayo/carplay/view/patch/WindowSurface;->forgetSurface()V

    .line 55
    iget-object p1, p0, Lcom/adayo/carplay/view/ui/activity/MainActivity$1;->this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-static {p1}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->access$100(Lcom/adayo/carplay/view/ui/activity/MainActivity;)Lcom/adayo/carplay/view/CarPlayApplication;

    move-result-object p1

    const/4 v0, 0x0

    iget-object v1, p0, Lcom/adayo/carplay/view/ui/activity/MainActivity$1;->this$0:Lcom/adayo/carplay/view/ui/activity/MainActivity;

    invoke-static {v1}, Lcom/adayo/carplay/view/ui/activity/MainActivity;->access$000(Lcom/adayo/carplay/view/ui/activity/MainActivity;)J

    move-result-wide v1

    invoke-virtual {p1, v0, v1, v2}, Lcom/adayo/carplay/view/CarPlayApplication;->setSurface(Landroid/view/Surface;J)V

    return-void
.end method
