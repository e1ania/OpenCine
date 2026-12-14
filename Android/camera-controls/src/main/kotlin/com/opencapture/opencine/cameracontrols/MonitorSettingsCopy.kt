package com.opencapture.opencine.cameracontrols

/** Operator help shared by the settings compositions (Swift `MonitorSettingsCopy`). */
public object MonitorSettingsCopy {
    /** The Feed Upscaler help on the Link tab's Processing card, in every app (A2-78). */
    public const val feedUpscaler: String =
        "实时画面如何放大以填满屏幕。相机送来的像素远少于屏幕，所以总要有一步放大。关闭是直接采样，快速是固定的锐化核，高质量是系统空间放大。\n\nAI 属于另一类：它是机器学习模型，会「推断」相机根本没拍到的细节。观感最锐利，但补出的细密纹理是编的（只是看起来合理），可能暗示镜头并没有记录到的清晰度。判断焦点请以高质量或快速为准，AI 只当观看辅助，不要当作依据。\n\n只显示本设备支持的选项。"

    public const val keepScreenAwake: String =
        "本 App 处于活动状态时保持屏幕常亮。关闭后使用设备正常的自动锁屏设置。设备过热时系统仍可能降低屏幕亮度。"

    /** The REC border switch's help (Settings > Display). Swift `MonitorSettingsCopy.recordingBorder`. */
    public const val recordingBorder: String =
        "相机录制时在屏幕四周显示红框，隔着片场也能看见。仅用于显示。"

    /** The device battery switch's help (Settings > Display). Swift `MonitorSettingsCopy.deviceBattery`. */
    public const val deviceBattery: String =
        "在相机电量旁显示本机（手机或平板）的电量，因为监看界面上系统状态栏是隐藏的。关闭后只显示相机电量。"

    /**
     * Automatic reports, one disclosure on every platform (A2-37). It states what the shared
     * reporter sends: crashes and hangs, live-feed reports and session health counts, with no
     * images, footage or location.
     */
    public const val automaticReports: String =
        "可选：通过 Sentry 向 OpenCapture 发送崩溃、卡死、图传报告和会话健康计数。默认关闭。随时可关且不影响任何功能。上传会等到你离开相机 Wi-Fi 后进行。自动报告不包含任何图像，不含素材与 GPS 位置。Sentry 会收到连接的 IP。详见下方「报告隐私」。"

    /**
     * Shown in place of the false colour and zebra settings while the camera has not named its colour
     * curve (product ruling 2026-10-16). Swift twin: `MonitorSettingsCopy.sourceCurveUnknown`.
     */
    public const val sourceCurveUnknown: String =
        "正在等待相机上报色彩曲线。上报后伪色、斑马纹和 LUT 曝光会自动恢复。"

    /**
     * The reliability-report paragraph of every app's bundled privacy text, the same facts as the
     * websites: the random install identifier made on opt-in and deleted on opt-out, and the toggle's place.
     */
    public const val reliabilityReportsPrivacy: String =
        "可选可靠性报告\n在你同意后，已配置的构建会通过 Sentry 发送崩溃、卡死、图传和连接失败诊断（仅故障类别，绝不含错误文本）、App/系统/设备版本和会话健康计数，并附一个随机安装标识——它在选择加入时生成、退出时删除。自动报告不含任何图像，不含素材、截图、原始相机数据包和 GPS 位置。Sentry 会收到连接的 IP。事件存储位于德国，部分服务商处理可能跨境进行。\n随时可在「操作员设置 > 系统」中关闭上报，且不影响任何功能。关闭会清除待上传的 SDK 数据并删除安装标识，但不会删除已收到的报告。如需删除请联系我们（私下沟通）。网站上的隐私政策说明了保留期限、跨境传输和你的权利。"
}
