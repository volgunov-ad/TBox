.class Lcom/adayo/androidauto/service/AAService$6$3;
.super Ljava/lang/Object;
.source "AAService.java"

# interfaces
.implements Ljava/lang/Runnable;


# annotations
.annotation system Ldalvik/annotation/EnclosingMethod;
    value = Lcom/adayo/androidauto/service/AAService$6;->onVideoFocusModeChange(II)V
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# instance fields
.field final synthetic this$1:Lcom/adayo/androidauto/service/AAService$6;

.field final synthetic val$focusMode:I

.field final synthetic val$reason:I


# direct methods
.method constructor <init>(Lcom/adayo/androidauto/service/AAService$6;II)V
    .locals 0

    .line 756
    iput-object p1, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iput p2, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$focusMode:I

    iput p3, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$reason:I

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public run()V
    .locals 5

    .line 759
    iget v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$focusMode:I

    sget v1, Lcom/google/android/projection/protocol/VideoSink;->VIDEO_FOCUS_PROJECTED:I

    const-string v2, "AHU.AAS.20240704"

    if-ne v0, v1, :cond_1

    .line 762
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object v0

    if-eqz v0, :cond_0

    const-string v0, "onVideoFocusModeChange mPromptView set GONE"

    .line 763
    invoke-static {v2, v0}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 764
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object v0

    const/16 v1, 0x8

    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V

    .line 766
    :cond_0
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService;->mMainHandler:Landroid/os/Handler;

    const/16 v1, 0x67

    invoke-virtual {v0, v1}, Landroid/os/Handler;->sendEmptyMessage(I)Z

    goto :goto_1

    .line 767
    :cond_1
    iget v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$focusMode:I

    sget v1, Lcom/google/android/projection/protocol/VideoSink;->VIDEO_FOCUS_NATIVE:I

    if-ne v0, v1, :cond_2

    iget v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$reason:I

    if-nez v0, :cond_2

    .line 769
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$1900(Lcom/adayo/androidauto/service/AAService;)Landroid/content/Context;

    move-result-object v0

    invoke-static {v0}, Lcom/adayo/androidauto/utils/Utils;->startHome(Landroid/content/Context;)V

    goto :goto_1

    .line 772
    :cond_2
    iget v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$reason:I

    sget-object v1, Lcom/google/android/projection/proto/Protos$VideoFocusReason;->PHONE_SCREEN_OFF:Lcom/google/android/projection/proto/Protos$VideoFocusReason;

    .line 773
    invoke-virtual {v1}, Lcom/google/android/projection/proto/Protos$VideoFocusReason;->getNumber()I

    move-result v1

    if-eq v0, v1, :cond_3

    .line 774
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$1900(Lcom/adayo/androidauto/service/AAService;)Landroid/content/Context;

    move-result-object v0

    invoke-virtual {v0}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;

    move-result-object v0

    const v1, 0x7f090027

    invoke-virtual {v0, v1}, Landroid/content/res/Resources;->getString(I)Ljava/lang/String;

    move-result-object v0

    goto :goto_0

    :cond_3
    const-string v0, "Please turn phone screen on."

    .line 777
    :goto_0
    new-instance v1, Ljava/lang/StringBuilder;

    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "onVideoFocusModeChange,message="

    invoke-virtual {v1, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v2, v0}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 782
    :goto_1
    iget v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->val$focusMode:I

    sget v1, Lcom/google/android/projection/protocol/VideoSink;->VIDEO_FOCUS_PROJECTED:I

    const/16 v3, 0x2717

    const/4 v4, 0x1

    if-ne v0, v1, :cond_4

    .line 784
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$2900(Lcom/adayo/androidauto/service/AAService;)Z

    move-result v0

    if-nez v0, :cond_6

    .line 785
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0, v4}, Lcom/adayo/androidauto/service/AAService;->access$2902(Lcom/adayo/androidauto/service/AAService;Z)Z

    const-string v0, "isCurrFrameSpsPps 3..."

    .line 786
    invoke-static {v2, v0}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 788
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService;->mMainHandler:Landroid/os/Handler;

    const-wide/16 v1, 0xbb8

    invoke-virtual {v0, v3, v1, v2}, Landroid/os/Handler;->sendEmptyMessageDelayed(IJ)Z

    goto :goto_3

    .line 791
    :cond_4
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$600(Lcom/adayo/androidauto/service/AAService;)Lcom/adayo/androidauto/video/AAProjectionRenderer;

    move-result-object v0

    if-eqz v0, :cond_5

    # Removed stock 300ms Thread.sleep on UI thread: it froze UI and raced with
    # handleCodecConfig / VIDEO_FOCUS_PROJECTED, wiping isKeyFrameData after SPS/PPS arrived.
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    const/4 v1, 0x0

    invoke-static {v0, v1}, Lcom/adayo/androidauto/service/AAService;->access$2902(Lcom/adayo/androidauto/service/AAService;Z)Z

    .line 798
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$600(Lcom/adayo/androidauto/service/AAService;)Lcom/adayo/androidauto/video/AAProjectionRenderer;

    move-result-object v0

    invoke-virtual {v0, v1}, Lcom/adayo/androidauto/video/AAProjectionRenderer;->setIsKeyFrameData(Z)V

    .line 799
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v0}, Lcom/adayo/androidauto/service/AAService;->access$600(Lcom/adayo/androidauto/service/AAService;)Lcom/adayo/androidauto/video/AAProjectionRenderer;

    move-result-object v0

    invoke-virtual {v0, v4}, Lcom/adayo/androidauto/video/AAProjectionRenderer;->setFrameCount(I)V

    .line 800
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$6$3;->this$1:Lcom/adayo/androidauto/service/AAService$6;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService$6;->this$0:Lcom/adayo/androidauto/service/AAService;

    iget-object v0, v0, Lcom/adayo/androidauto/service/AAService;->mMainHandler:Landroid/os/Handler;

    invoke-virtual {v0, v3}, Landroid/os/Handler;->removeMessages(I)V

    const-string v0, "isCurrFrameSpsPps 5..."

    .line 801
    invoke-static {v2, v0}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    goto :goto_3

    :cond_5
    const-string v0, "isCurrFrameSpsPps 5...mProjectionRenderer is null"

    .line 803
    invoke-static {v2, v0}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    :cond_6
    :goto_3
    return-void
.end method
