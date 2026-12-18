# HSRoutes i18n Key 注释

> 由 `strings-rename-plan.md` 自动提取。

## 3.1 `app` — 应用标识

| key | 默认值 | i18n 注释 |
|---|---|---|
| `app_name` | HSRoutes | 品牌名，勿翻译 |
| `app_name_subtitle` | 线路库 | AppBar 主标题旁的副标题；保持 2–4 字 |
| `app_name_full` | HSRoutes 线路库 | 系统启动器中显示的完整应用名；含品牌名"HSRoutes"勿翻译 |

## 3.2 `shell` — 应用外壳

| key | 默认值 | i18n 注释 |
|---|---|---|
| `shell_nav_explore` | 探索 | 底部导航栏标签；保持 2 字 |
| `shell_nav_library` | 管理 | 底部导航栏标签；保持 2 字 |
| `shell_nav_bulletin` | 公告 | 底部导航栏标签；保持 2 字 |
| `shell_nav_settings` | 设置 | 底部导航栏标签；保持 2 字 |
| `shell_fab_launch_hmmsim2` | 启动 Hmmsim 2 | FAB tooltip；"Hmmsim 2"为产品名勿翻译 |
| `shell_fab_launch_hmmsim_legacy` | 启动 Hmmsim Legacy | FAB tooltip；"Hmmsim Legacy"勿翻译 |
| `shell_fab_launch_hmmsim1` | 启动 Hmmsim 1 | FAB tooltip；"Hmmsim 1"勿翻译 |
| `shell_fab_launch_generic` | 启动 Hmmsim | 未检测到具体版本时的 FAB tooltip；"Hmmsim"勿翻译 |
| `shell_toast_no_game_installed` | 未检测到已安装的 Hmmsim 软件 | Toast，短暂显示；"Hmmsim"勿翻译 |
| `shell_search_placeholder` | 搜索作品… | 搜索框占位文本 |
| `shell_empty_select_pack` | 从左侧选择作品以查看详情 | 平板双栏布局中右侧空态提示 |
| `shell_cd_clear_search` | 清除搜索 | 无障碍：搜索栏清除按钮 |

## 3.3 `game` — 游戏检测与启动

| key | 默认值 | i18n 注释 |
|---|---|---|
| `game_error_launch_intent` | 无法获取 %s 的启动 Intent | %s = 包名 (packageName)；Toast/错误提示 |
| `game_error_launch_failed` | 启动失败: %s | %s = 异常消息；Toast/错误提示 |
| `game_detected_hmmsim2` | Hmmsim 2 | 设置页"已安装游戏"显示文字；"Hmmsim 2"勿翻译 |
| `game_detected_hmmsim_legacy` | Hmmsim Legacy | 产品名勿翻译 |
| `game_detected_hmmsim1` | Hmmsim 1 | 产品名勿翻译 |
| `game_detected_none` | 未安装 | 无检测到游戏时的显示文字 |

## 3.4 `splash` — 启动检查

| key | 默认值 | i18n 注释 |
|---|---|---|
| `splash_btn_grant_storage` | 授予存储权限 | 按钮 |
| `splash_btn_retry_failed` | 重试失败项 | 按钮 |
| `splash_btn_enter_offline` | 离线进入 | 按钮 |
| `splash_cd_copy_error_log` | 复制错误日志 | 无障碍：复制错误日志按钮（区分 `common_cd_copy_error`） |
| `splash_cd_success` | 成功 | 无障碍：检查项成功图标 |
| `splash_cd_warning` | 警告 | 无障碍：检查项警告图标 |
| `splash_cd_error` | 失败 | 无障碍：检查项失败图标 |
| `splash_task_identity` | 获取设备信息 | 检查清单步骤名 |
| `splash_task_local_scan` | 扫描本地内容 | 检查清单步骤名 |
| `splash_task_source` | 加载索引 | 检查清单步骤名 |
| `splash_task_catalog` | 加载作品目录 | 检查清单步骤名 |
| `splash_task_ugc_popularity` | 加载用户交互数据 | 检查清单步骤名 |
| `splash_task_permission` | 获取权限 | 检查清单步骤名 |
| `splash_task_permission_awaiting` | 请在下方确认授予权限 | 等待用户操作时的提示 |
| `splash_permission_storage_desc` | HSRoutes 需要存储权限以访问 Hmmsim 的线路文件。 | 权限说明文案；"HSRoutes""Hmmsim"勿翻译 |
| `splash_permission_notification_desc` | HSRoutes 需要通知权限以在下载完成时提醒您。 | 权限说明文案；"HSRoutes"勿翻译 |
| `splash_btn_grant_notification` | 授予通知权限 | 按钮 |
| `splash_btn_open_notification_settings` | 前往设置开启通知 | 按钮；通知权限被拒绝后显示 |
| `splash_btn_skip_notification` | 跳过（不推荐） | 按钮；跳过通知权限 |

## 3.5 `explore` — 探索页

| key | 默认值 | i18n 注释 |
|---|---|---|
| `explore_banner_offline` | 离线模式。现在显示的是上次同步的缓存数据。 | 页顶提示横幅 |
| `explore_banner_ugc_failed` | 热门作品数据加载失败，无法按热度排序。其他功能可正常使用。 | 页顶警告横幅 |
| `explore_sort_popularity` | 按热度 | 排序 Chip 标签；保持简短 |
| `explore_sort_time` | 按时间 | 排序 Chip 标签；保持简短 |
| `explore_filter_updatable` | 可更新 | 筛选 Chip；保持简短 |
| `explore_filter_not_installed` | 未安装 | 筛选 Chip；保持简短 |
| `explore_filter_installed` | 已安装 | 筛选 Chip；保持简短 |
| `explore_filter_label_status` | 状态 | 筛选器未选中时的默认标签 |
| `explore_empty_no_data` | 暂无作品数据 | 空态提示 |

## 3.6 `library` — 管理页

| key | 默认值 | i18n 注释 |
|---|---|---|
| `library_dialog_delete_title` | 确认删除 | 删除确认对话框标题 |
| `library_dialog_uninstall_message` | 确定卸载 %1$s (%2$s) 吗？ | %1$s=作品名, %2$s=平台名 |
| `library_dialog_delete_pack_message` | 确定删除 %1$s (%2$s) v%3$s 吗？ | %1$s=作品ID, %2$s=平台名, %3$s=版本号 |
| `library_dialog_delete_switched_message` | 确定删除列车替换内容包 %1$s (%2$s) (%3$s) 吗？ | %1$s=父作品ID, %2$s=列车摘要, %3$s=平台名 |
| `library_dialog_delete_file_message` | 确定删除 %s 吗？ | %s=文件名 |
| `library_btn_import_zip` | 导入 ZIP | 工具栏按钮 |
| `library_btn_train_switch` | 列车替换 | 工具栏按钮 |
| `library_cd_refresh` | 刷新 | 无障碍：刷新按钮 |
| `library_banner_updates` | 发现 %d 个更新 | %d=可更新数量；横幅文案（多语言需评估 plurals） |
| `library_btn_view_updates` | 查看 | 更新横幅上的按钮；保持 2 字 |
| `library_section_download_queue` | 下载队列 | 分区标题 |
| `library_section_installed` | 已安装作品 | 分区标题 |
| `library_section_other_files` | 其他本地文件 | 分区标题 |
| `library_empty_title` | 还没有安装内容 | 空态标题 |
| `library_empty_subtitle` | 前往探索页下载作品 | 空态副标题 |
| `library_badge_needs_import` | 需导入 | Hmmsim Legacy 文件需手动导入的徽标；空间极有限，保持 3 字以内 |
| `library_label_switched_route` | 列车替换: %s | %s=列车摘要；卡片标签 |
| `library_cd_open_detail` | 查看详情 | 无障碍：下载队列卡片点击 |
| `library_sort_label` | 排序 | 排序控件标签 |
| `library_sort_default` | 默认 | 排序选项 |
| `library_sort_recent` | 最近修改 | 排序选项 |
| `library_sort_size` | 占用空间 | 排序选项 |
| `library_sort_name` | 名称 | 排序选项 |
| `library_sort_chip_value` | 排序: %s | %s=排序方式名 |
| `library_chip_updatable_count` | 可更新 (%d) | %d=可更新数 |
| `library_section_count` | %d 项 | %d=项目数量（多语言需评估 plurals） |
| `library_badge_delisted` | 在远程一侧已不存在 | 文件状态徽标 |
| `library_badge_external` | 外部导入 | 文件状态徽标 |

## 3.7 `detail` — 作品详情

| key | 默认值 | i18n 注释 |
|---|---|---|
| `detail_empty_not_found` | 未找到作品 | 空态提示 |
| `detail_tab_download` | 下载 | Tab 标签；保持 2 字 |
| `detail_tab_comments` | 评论 | Tab 标签；保持 2 字 |
| `detail_reposted_by` | 由 %1$s 转载 | %1$s=转载者名 |
| `detail_link_pack_homepage` | 作品主页 | 链接标签 |
| `detail_link_author_homepage` | 作者主页 | 链接标签 |
| `detail_link_uploader_homepage` | 上传者主页 | 链接标签（修正原 key `repost` 语义偏差） |
| `detail_link_origin_homepage` | 原作者主页 | 链接标签 |
| `detail_contact_title` | 联络信息 | 区域标题 |
| `detail_contact_role_origin` | 原作 | 角色标签；保持 2 字 |
| `detail_contact_role_repost` | 转载 | 角色标签；保持 2 字 |
| `detail_chip_current_game` | 当前程序 | 平台卡片顶部 Chip |
| `detail_btn_update` | 更新 | 操作按钮；保持简短 |
| `detail_btn_uninstall` | 卸载 | 操作按钮；保持简短 |
| `detail_btn_delete_file` | 删除文件 | 操作按钮 |
| `detail_btn_switch_train` | 替换列车 | 操作按钮 |
| `detail_btn_history_versions` | 历史 (%d) | %d=历史版本数量；按钮文案，空间有限 |
| `detail_btn_continue_download` | 继续下载 | 预下载网页底部的确认按钮 |
| `detail_col_status` | 状态 | 信息表格列标签 |
| `detail_col_installed` | 已安装 | 信息表格列标签 |
| `detail_col_current_version` | 当前版本 | 信息表格列标签 |
| `detail_col_latest` | 最新版本 | 信息表格列标签 |
| `detail_col_size` | 大小 | 信息表格列标签 |
| `detail_status_latest` | 已是最新 | 状态值 |
| `detail_status_downloaded` | 已下载 | 状态值；仅用于 Hmmsim Legacy 的"已下载待手动导入"场景 |
| `detail_hint_hmmsim_legacy_import` | Hmmsim Legacy 内容无法自动安装；文件已下载到 HSRoutesDownload，需要在 Hmmsim Legacy 软件内手动选择导入；导入后可删除文件 | 长文本提示；"Hmmsim Legacy""HSRoutesDownload"勿翻译 |
| `detail_hint_platform_mismatch` | 此版本适用于 %1$s，您当前安装的是 %2$s，需安装对应软件后才能使用 | %1$s=目标平台, %2$s=当前平台 |
| `detail_hint_battery_restricted` | 系统省电策略可能导致切屏/熄屏时下载中断。可在系统设置中将 HSRoutes 的省电策略调整为不受限制 | 长文本提示；"HSRoutes"勿翻译 |
| `detail_hint_offline_no_download` | 当前为离线模式，无法下载 | 提示文案 |
| `detail_dialog_uninstall_title` | 确认卸载 | 对话框标题 |
| `detail_dialog_uninstall_message` | 确定要卸载 %1$s (%2$s) 吗？本地文件将被删除。 | %1$s=作品ID, %2$s=平台名 |
| `detail_dialog_version_change_title` | 确认更换版本 | 对话框标题 |
| `detail_dialog_version_change_message` | 将从 v%1$s 更换至 v%2$s。已安装的版本将在下载完成后替换。 | %1$s=旧版本号, %2$s=新版本号 |
| `detail_btn_confirm_version_change` | 确认更换 | 对话框确认按钮 |
| `detail_btn_confirm_uninstall` | 确认卸载 | 对话框确认按钮 |
| `detail_version_picker_title` | 选择版本 (%s) | %s=平台名；底部弹窗标题 |
| `detail_version_picker_subtitle` | 共 %d 个可用版本 | %d=版本数量（多语言需评估 plurals） |
| `detail_version_cd_installed` | 已安装 | 无障碍：版本列表中已安装标记 |
| `detail_version_badge_latest` | 最新 | 版本列表徽标；保持 2 字 |
| `detail_version_badge_installed` | 已安装 | 版本列表徽标 |
| `detail_version_empty_no_file` | 暂无可下载文件 | 版本列表中无文件时的空态提示 |

## 3.8 `comments` — 用户评论

| key | 默认值 | i18n 注释 |
|---|---|---|
| `comments_title` | 用户评论 | 评论区标题 |
| `comments_banner_ad_warning` | 风险提示：当前页面内可能有第三方平台嵌入的广告。受限于外部网页机制，本应用无法读取或干预其内容。广告中可能存在违规高风险信息，切勿轻信。 | 长文本安全警告；底部横幅 |
| `comments_dialog_oauth_title` | 由网页弹出的窗口 | OAuth 弹窗标题 |

## 3.9 `uploader` — 上传者资料

| key | 默认值 | i18n 注释 |
|---|---|---|
| `uploader_label_email` | 联系 | 字段标签 |
| `uploader_label_homepage` | 主页 | 字段标签 |
| `uploader_empty_no_works` | 该作者暂无作品 | 空态提示 |
| `uploader_tab_works` | 作品 | Tab 标签；保持 2 字 |

## 3.10 `bulletin` — 公告

| key | 默认值 | i18n 注释 |
|---|---|---|
| `bulletin_empty` | 暂无公告 | 空态提示 |

## 3.11 `settings` — 设置

| key | 默认值 | i18n 注释 |
|---|---|---|
| `settings_section_display` | 显示 | 区域标题 |
| `settings_prefer_english` | 优先显示英文名称 | 开关标题。⚠️ 在 Shell 中被复用为图标 CD，见附注 |
| `settings_prefer_english_desc` | 作品名、原作者名将优先使用英文 | 开关副标题 |
| `settings_popularity_sort` | 按热度排序 | 开关标题（展开 `pop` 缩写） |
| `settings_close_after_launch` | 用图标按钮启动 Hmmsim 时一并关闭 HSRoutes | 开关标题；"Hmmsim""HSRoutes"勿翻译 |
| `settings_close_after_launch_desc` | 除非您的手机运行内存微小，否则一般不必要这样做 | 开关副标题 |
| `settings_section_network_storage` | 网络与存储 | 区域标题 |
| `settings_ugc_source` | 启用热度统计和评论 | 开关标题 |
| `settings_source_config` | 源服务器配置 | 列表项标题 |
| `settings_section_about` | 关于 | 区域标题 |
| `settings_device_uuid` | 设备 UUID | 列表项标题；"UUID"勿翻译 |
| `settings_uuid_generating` | 正在生成… | UUID 加载中占位文字 |
| `settings_toast_uuid_copied` | 已复制 UUID | Toast；"UUID"勿翻译 |
| `settings_cd_copy_uuid` | 复制 UUID | 无障碍：复制 UUID 按钮 |
| `settings_diag_log` | 诊断日志 | 列表项标题 |
| `settings_diag_log_desc` | 查看启动与同步诊断日志 | 列表项副标题 |
| `settings_version` | %s v%s | %1$s=应用名, %2$s=版本号（建议后续文案改为 `%1$s v%2$s` 以符合 Lint） |
| `settings_dialog_source_title` | 源服务器配置 | 对话框标题 |
| `settings_dialog_source_servers_label` | 索引服务器 (每行一个) | 对话框输入框标签 |
| `settings_dialog_source_empty_hint` | 留空使用默认值 | 对话框输入框辅助文字 |
| `settings_refresh_data_desc` | 重新加载索引与作品目录 | 列表项副标题（保留 `data` 语义） |
| `settings_cache_management` | 缓存管理 | 列表项标题 |
| `settings_cache_management_desc` | 查看和清除应用缓存 | 列表项副标题 |
| `settings_view_oss_licenses` | 查看开放源代码软件许可协议 | 列表项标题 |

## 3.12 `cache` — 缓存管理

| key | 默认值 | i18n 注释 |
|---|---|---|
| `cache_title` | 缓存管理 | 页面标题 |
| `cache_total_usage` | 缓存总占用 |  |
| `cache_lq_images` | 缩略图缓存 |  |
| `cache_hq_images` | 高清图片缓存 |  |
| `cache_catalog_snapshot` | 作品目录缓存 |  |
| `cache_zip_inspection` | ZIP 信息缓存 |  |
| `cache_download_temp` | 未完成的下载任务 |  |
| `cache_switch_temp` | 未完成的列车替换任务 |  |

## 3.13 `oss` — 开源许可

| key | 默认值 | i18n 注释 |
|---|---|---|
| `oss_licenses_title` | 开放源代码软件许可协议 | 页面标题 |

## 3.14 `train_switch` — 列车替换

| key | 默认值 | i18n 注释 |
|---|---|---|
| `train_switch_title` | 列车替换 | 页面标题 |
| `train_switch_step_indicator` | 步骤 %1$d / %2$d | %1$d=当前步, %2$d=总步数 |
| `train_switch_step1_hint` | 选择包含要使用的路线的内容文件 | 步骤 1 说明 |
| `train_switch_step2_hint` | 选择包含要使用的列车的内容文件 | 步骤 2 说明 |
| `train_switch_step3_hint` | 选择要使用的列车 | 步骤 3 说明 |
| `train_switch_empty_no_packs` | 没有已安装的 Hmmsim 2 内容文件 | 空态提示；"Hmmsim 2"勿翻译 |
| `train_switch_banner_hmmsim2_only` | 仅支持 Hmmsim 2 内容文件 | 提示横幅；"Hmmsim 2"勿翻译 |
| `train_switch_badge_unsupported` | 不支持 | 列表项徽标；保持简短 |
| `train_switch_train_count` | %d 列车 | %d=列车数量（多语言需评估 plurals） |
| `train_switch_btn_start` | 开始合成 | 按钮 |
| `train_switch_phase_prepare` | 正在准备… | 进度提示 |
| `train_switch_phase_copy_railway` | 正在复制路线数据… | 进度提示 |
| `train_switch_phase_copy_train` | 正在复制列车数据… | 进度提示 |
| `train_switch_phase_rewrite` | 正在改写路线文件… | 进度提示 |
| `train_switch_phase_finalize` | 正在进行收尾工作… | 进度提示 |
| `train_switch_status_done` | 操作完成 | 结果状态提示 |
| `train_switch_status_failed` | 操作失败 | 结果状态提示 |
| `train_switch_label_route_source` | 路线来源 | 字段标签 |
| `train_switch_label_train_source` | 列车来源 | 字段标签 |
| `train_switch_label_selected_trains` | 选择的列车 | 字段标签 |
| `train_switch_search_placeholder` | 搜索文件… | 搜索框占位文本 |
| `train_switch_dialog_busy_title` | 操作进行中 | 对话框标题 |
| `train_switch_dialog_busy_message` | 正在进行中，请等待完成后再操作。 | 对话框内容 |

## 3.15 `import_zip` — 导入 ZIP

| key | 默认值 | i18n 注释 |
|---|---|---|
| `import_zip_title` | 导入 ZIP 文件 | 对话框标题 |
| `import_zip_hint_target_dir` | 文件将被导入到 Hmmsim 2 的资源目录中。 | 说明文案；"Hmmsim 2"勿翻译 |
| `import_zip_status_copying` | 正在复制文件… | 进度状态提示 |
| `import_zip_status_validating` | 正在验证… | 进度状态提示 |
| `import_zip_dialog_overwrite_message` | 文件 %s 已存在，是否覆盖？ | %s=文件名；确认对话框内容 |
| `import_zip_status_success` | 导入成功！ | 结果状态提示 |
| `import_zip_error_not_zip` | 文件不是有效的 ZIP 包 | 错误提示 |
| `import_zip_error_not_hmmsim` | 这不是有效的 Hmmsim 内容包（缺少必需的文件结构） | 错误提示；"Hmmsim"勿翻译 |
| `import_zip_error_non_utf8` | ZIP 包含非 UTF-8 编码的文件名 | 错误提示 |
| `import_zip_btn_import` | 导入 | 对话框按钮 |
| `import_zip_btn_overwrite` | 覆盖 | 对话框按钮 |

## 3.16 `update` — 应用更新

| key | 默认值 | i18n 注释 |
|---|---|---|
| `update_title` | 发现新版本 v%s | %s=新版本号；弹窗标题 |
| `update_btn_download` | 前往下载 | 弹窗按钮 |

## 3.17 `sync_log` — 诊断日志

| key | 默认值 | i18n 注释 |
|---|---|---|
| `sync_log_title` | 诊断日志 | 底部弹窗标题 |
| `sync_log_btn_copy_all` | 复制全部 | 按钮 |
| `sync_log_btn_clear` | 清除 | 按钮 |

## 3.18 `legacy` — 旧版迁移

| key | 默认值 | i18n 注释 |
|---|---|---|
| `legacy_banner_text` | 此设备上之前安装了旧版 Hmmsim 线路库软件。您可以卸载旧版。 | 横幅长文本；"Hmmsim"勿翻译 |
| `legacy_btn_uninstall` | 卸载旧版软件 | 横幅按钮 |

## 3.19 `transfer` — 下载/传输

| key | 默认值 | i18n 注释 |
|---|---|---|
| `transfer_channel_progress_name` | 作品下载进度 | 系统通知渠道名；用户在系统设置中可见 |
| `transfer_channel_progress_desc` | 下载进度的通知 | 系统通知渠道描述 |
| `transfer_channel_result_name` | 作品下载结果 | 系统通知渠道名 |
| `transfer_channel_result_desc` | 下载完成或失败的通知 | 系统通知渠道描述 |
| `transfer_notification_complete` | 下载完成 | 通知标题 |
| `transfer_notification_complete_hmmsim_legacy` | 已下载至 HSRoutesDownload，请在 Hmmsim Legacy 软件内选择导入 | Hmmsim Legacy 专用通知内容；"HSRoutesDownload""Hmmsim Legacy"勿翻译 |
| `transfer_notification_failed` | 下载失败 | 通知标题（默认错误） |
| `transfer_error_zip_signature` | ZIP 签名校验失败：文件不是有效的 ZIP 包 | 下载过程中的错误消息 |
| `transfer_error_disk_space` | 磁盘空间不足：需要 %1$s，可用 %2$s | %1$s=所需空间, %2$s=可用空间 |
| `transfer_status_paused` | 已暂停 | 下载状态文字 |
| `transfer_status_failed` | 下载失败 | 下载状态文字（内联 UI） |
| `transfer_task_downloading` | 正在下载 v%s | %s=版本号；进度文案 |
| `transfer_task_updating` | 正在更新至 v%s | %s=版本号 |
| `transfer_task_changing_version` | 正在更换至 v%s | %s=版本号 |
| `transfer_task_paused` | 已暂停 v%s | %s=版本号 |
| `transfer_task_pending` | 正在排队 v%s | %s=版本号 |
| `transfer_task_verifying` | 正在校验 v%s | %s=版本号 |
| `transfer_task_pending_hint` | 等待下载队列… | 进度副文案 |
| `transfer_task_verifying_hint` | 正在验证文件完整性… | 进度副文案 |

## 3.20 `common` — 通用共享

| key | 默认值 | i18n 注释 |
|---|---|---|
| `common_btn_cancel` | 取消 | 通用按钮；多处使用 |
| `common_btn_retry` | 重试 | 通用按钮 |
| `common_btn_done` | 完成 | 通用按钮 |
| `common_btn_next` | 下一步 | 通用按钮 |
| `common_btn_back` | 上一步 | 通用按钮 |
| `common_btn_pause` | 暂停 | 通用按钮 |
| `common_btn_resume` | 继续 | 通用按钮 |
| `common_btn_dismiss` | 移除 | 通用按钮；用于从队列移除失败任务 |
| `common_btn_delete` | 删除 | 通用按钮 |
| `common_btn_save` | 保存 | 通用按钮 |
| `common_btn_download` | 下载 | 通用按钮；保持简短 |
| `common_cd_back` | 返回 | 无障碍：返回箭头；多处使用 |
| `common_cd_close` | 关闭 | 无障碍：关闭按钮 |
| `common_cd_collapse` | 收起 | 无障碍：收起展开切换 |
| `common_cd_expand` | 展开 | 无障碍：收起展开切换 |
| `common_cd_delete` | 删除 | 无障碍：删除按钮 |
| `common_cd_uninstall` | 卸载 | 无障碍：卸载按钮 |
| `common_cd_copied` | 已复制 | 无障碍：复制成功状态 |
| `common_cd_copy_error` | 复制错误信息 | 无障碍：复制错误信息按钮 |
| `common_filter_all` | 全部 | 筛选器选项；探索页和管理页共用 |
| `common_filter_label_platform` | 平台 | 筛选器默认标签；探索页和管理页共用 |
| `common_empty_no_match` | 未找到匹配的作品 | 空态提示；探索页和管理页共用 |
| `common_status_not_installed` | 未安装 | 状态标签；详情页和管理页共用 |
| `common_btn_refresh_data` | 刷新数据 | 按钮/列表项文案；设置页、探索页、详情页共用 |
