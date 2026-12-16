.class Lcom/adayo/androidauto/service/AAService$5;
.super Landroid/os/Handler;
.source "AAService.java"


# annotations
.annotation system Ldalvik/annotation/EnclosingClass;
    value = Lcom/adayo/androidauto/service/AAService;
.end annotation

.annotation system Ldalvik/annotation/InnerClass;
    accessFlags = 0x0
    name = null
.end annotation


# instance fields
.field final synthetic this$0:Lcom/adayo/androidauto/service/AAService;


# direct methods
.method constructor <init>(Lcom/adayo/androidauto/service/AAService;)V
    .locals 0

    .line 578
    iput-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-direct {p0}, Landroid/os/Handler;-><init>()V

    return-void
.end method


# virtual methods
.method public handleMessage(Landroid/os/Message;)V
    .locals 6

    .line 581
    iget p1, p1, Landroid/os/Message;->what:I

    const/16 v0, 0x8

    const-string v1, "AHU.AAS.20240704"

    packed-switch p1, :pswitch_data_0

    packed-switch p1, :pswitch_data_1

    goto/16 :goto_0

    :pswitch_0
    const-string p1, "MSG_AUTO_CONNECT_BT 1"

    .line 629
    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 631
    invoke-static {}, Lcom/adayo/androidauto/bt/BTApi;->getInstance()Lcom/adayo/androidauto/bt/BTApi;

    move-result-object p1

    invoke-virtual {p1}, Lcom/adayo/androidauto/bt/BTApi;->getConnectBTPhoneAddress()Ljava/lang/String;

    move-result-object p1

    invoke-static {p1}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z

    move-result p1

    if-nez p1, :cond_2

    .line 632
    invoke-static {}, Lcom/adayo/androidauto/bt/BTApi;->getInstance()Lcom/adayo/androidauto/bt/BTApi;

    move-result-object p1

    invoke-static {}, Lcom/adayo/androidauto/bt/BTApi;->getInstance()Lcom/adayo/androidauto/bt/BTApi;

    move-result-object v0

    invoke-virtual {v0}, Lcom/adayo/androidauto/bt/BTApi;->getConnectBTPhoneAddress()Ljava/lang/String;

    move-result-object v0

    invoke-virtual {p1, v0}, Lcom/adayo/androidauto/bt/BTApi;->isHfpConnected(Ljava/lang/String;)Z

    move-result p1

    if-nez p1, :cond_2

    .line 633
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J

    move-result-wide v2

    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$2700(Lcom/adayo/androidauto/service/AAService;)J

    move-result-wide v4

    sub-long/2addr v2, v4

    const-wide/16 v4, 0x2710

    cmp-long p1, v2, v4

    if-lez p1, :cond_0

    const-string p1, "MSG_AUTO_CONNECT_BT 2"

    .line 634
    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 635
    invoke-static {}, Lcom/adayo/androidauto/bt/AdayoBtManager;->getInstance()Lcom/adayo/androidauto/bt/AdayoBtManager;

    move-result-object p1

    invoke-virtual {p1}, Lcom/adayo/androidauto/bt/AdayoBtManager;->autoConnectBT()V

    .line 637
    :cond_0
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    const/16 v0, 0x4e20

    invoke-virtual {p1, v0}, Lcom/adayo/androidauto/service/AAService;->sendAutoConnectBTMsg(I)V

    goto/16 :goto_0

    .line 617
    :pswitch_1
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$600(Lcom/adayo/androidauto/service/AAService;)Lcom/adayo/androidauto/video/AAProjectionRenderer;

    move-result-object p1

    if-eqz p1, :cond_1

    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$600(Lcom/adayo/androidauto/service/AAService;)Lcom/adayo/androidauto/video/AAProjectionRenderer;

    move-result-object p1

    invoke-virtual {p1}, Lcom/adayo/androidauto/video/AAProjectionRenderer;->getIsKeyFrameData()Z

    move-result p1

    if-nez p1, :cond_1

    invoke-static {}, Lcom/adayo/androidauto/patch/AAWindowPatch;->isLayoutSwitching()Z

    move-result p1

    if-eqz p1, :cond_timeout_send

    const-string p1, "isCurrFrameSpsPps MSG_IS_GET_KEY_FRAME_DATA:suppressed during layout switch"

    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    goto/16 :goto_0

    :cond_timeout_send
    .line 619
    new-instance p1, Landroid/content/Intent;

    invoke-direct {p1}, Landroid/content/Intent;-><init>()V

    const-string v0, "action.androidauto.VIDEO_DECODER_TIMEOUT"

    .line 620
    invoke-virtual {p1, v0}, Landroid/content/Intent;->setAction(Ljava/lang/String;)Landroid/content/Intent;

    .line 621
    iget-object v0, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-virtual {v0, p1}, Lcom/adayo/androidauto/service/AAService;->sendBroadcast(Landroid/content/Intent;)V

    const-string p1, "isCurrFrameSpsPps MSG_IS_GET_KEY_FRAME_DATA:Did not get the video keyframe"

    .line 623
    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    goto/16 :goto_0

    :cond_1
    const-string p1, "isCurrFrameSpsPps MSG_IS_GET_KEY_FRAME_DATA:get the video keyframe"

    .line 625
    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    goto/16 :goto_0

    .line 608
    :pswitch_2
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object p1

    if-eqz p1, :cond_2

    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    if-eq p1, v0, :cond_2

    .line 610
    invoke-static {}, Lcom/adayo/androidauto/AppInfor/AppInforManager;->getInstance()Lcom/adayo/androidauto/AppInfor/AppInforManager;

    move-result-object p1

    invoke-virtual {p1}, Lcom/adayo/androidauto/AppInfor/AppInforManager;->setMacListConnectState()V

    const-string p1, "MSG_IS_RESTART_APP:killProcess"

    .line 612
    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 613
    invoke-static {}, Landroid/os/Process;->myPid()I

    move-result p1

    invoke-static {p1}, Landroid/os/Process;->killProcess(I)V

    goto :goto_0

    .line 602
    :pswitch_3
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$2600(Lcom/adayo/androidauto/service/AAService;)V

    goto :goto_0

    .line 599
    :pswitch_4
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$2500(Lcom/adayo/androidauto/service/AAService;)V

    goto :goto_0

    .line 596
    :pswitch_5
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$2400(Lcom/adayo/androidauto/service/AAService;)V

    goto :goto_0

    .line 592
    :pswitch_6
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-virtual {p1}, Lcom/adayo/androidauto/service/AAService;->onActivityPause()V

    goto :goto_0

    .line 586
    :pswitch_7
    new-instance p1, Ljava/lang/StringBuilder;

    invoke-direct {p1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v2, "mPromptView is "

    invoke-virtual {p1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    iget-object v2, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {v2}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object v2

    invoke-virtual {p1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;

    invoke-virtual {p1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    invoke-static {v1, p1}, Lcom/adayo/androidauto/utils/AALog;->d(Ljava/lang/String;Ljava/lang/String;)V

    .line 587
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object p1

    if-eqz p1, :cond_2

    .line 588
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$300(Lcom/adayo/androidauto/service/AAService;)Landroid/view/View;

    move-result-object p1

    invoke-virtual {p1, v0}, Landroid/view/View;->setVisibility(I)V

    goto :goto_0

    .line 583
    :pswitch_8
    iget-object p1, p0, Lcom/adayo/androidauto/service/AAService$5;->this$0:Lcom/adayo/androidauto/service/AAService;

    invoke-static {p1}, Lcom/adayo/androidauto/service/AAService;->access$2300(Lcom/adayo/androidauto/service/AAService;)V

    :cond_2
    :goto_0
    return-void

    :pswitch_data_0
    .packed-switch 0x64
        :pswitch_8
        :pswitch_7
        :pswitch_6
        :pswitch_5
        :pswitch_4
        :pswitch_3
    .end packed-switch

    :pswitch_data_1
    .packed-switch 0x2716
        :pswitch_2
        :pswitch_1
        :pswitch_0
    .end packed-switch
.end method
