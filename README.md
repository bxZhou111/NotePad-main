# Android记事本应用

这是一个基于Android平台的简单记事本应用，使用Java编写，演示了Android应用开发的核心概念和最佳实践。

## 项目概述

本应用提供了基本的记事本功能，包括创建、编辑、查看和删除笔记，以及搜索和排序功能。它展示了Android应用开发中的关键技术，如ContentProvider、SQLite数据库、Activity生命周期管理等。

## 功能特性

- **笔记管理**：创建、编辑、查看和删除笔记
- **搜索功能**：按标题和内容搜索笔记
- **排序功能**：按修改日期排序笔记
- **时间戳**：自动记录笔记的创建和修改时间
- **文本导出**：支持将笔记导出为文本文件
- **实时文件夹**：支持在主屏幕创建实时文件夹显示笔记
- **剪贴板集成**：支持复制和粘贴笔记

## 技术实现

### 核心组件

1. **NotePad.java**：定义了内容提供者的契约类，包含了数据库表结构、列名和URI等常量定义。

2. **NotesList.java**：笔记列表界面，显示所有笔记，支持搜索和排序功能。

3. **NoteEditor.java**：笔记编辑界面，支持编辑笔记内容，使用自定义的LinedEditText实现带线条的文本编辑。

4. **NotePadProvider.java**：内容提供者，负责数据的存储和检索，使用SQLite数据库实现持久化存储。

5. **TitleEditor.java**：专门用于编辑笔记标题的界面。

6. **NotesLiveFolder.java**：支持创建实时文件夹的功能。

### 数据库设计

应用使用SQLite数据库存储笔记，数据库表结构如下：

```sql
CREATE TABLE notes (
    _id INTEGER PRIMARY KEY,
    title TEXT,
    note TEXT,
    created INTEGER NOT NULL DEFAULT (strftime('%s','now')),
    modified INTEGER NOT NULL DEFAULT (strftime('%s','now'))
);
```

### ContentProvider

应用使用ContentProvider实现数据访问，提供了以下URI：

- `content://com.google.provider.NotePad/notes`：访问所有笔记
- `content://com.google.provider.NotePad/notes/<id>`：访问特定ID的笔记
- `content://com.google.provider.NotePad/live_folders/notes`：用于实时文件夹

## 安装和使用

### 安装

1. 克隆项目到本地：

```bash
git clone https://github.com/yourusername/NotePad.git
```

2. 使用Android Studio打开项目

3. 构建并运行应用到Android设备或模拟器

### 使用

1. **创建笔记**：点击菜单中的"添加"按钮创建新笔记
2. **编辑笔记**：点击笔记列表中的任意笔记进行编辑
3. **搜索笔记**：使用搜索栏按标题和内容搜索笔记
4. **删除笔记**：长按笔记列表中的笔记，选择"删除"选项
5. **复制笔记**：长按笔记列表中的笔记，选择"复制"选项
6. **粘贴笔记**：点击菜单中的"粘贴"按钮从剪贴板创建新笔记

## 项目结构

```
app/
├── src/
│   └── main/
│       ├── AndroidManifest.xml  # 应用配置文件
│       ├── java/com/example/android/notepad/
│       │   ├── NoteEditor.java   # 笔记编辑界面
│       │   ├── NotePad.java      # 内容提供者契约类
│       │   ├── NotePadProvider.java  # 内容提供者
│       │   ├── NotesList.java    # 笔记列表界面
│       │   ├── NotesLiveFolder.java  # 实时文件夹支持
│       │   └── TitleEditor.java  # 标题编辑界面
│       └── res/                  # 资源文件
└── build.gradle  # 项目构建配置
```

## 技术要点

1. **ContentProvider模式**：实现了数据的统一访问接口，支持跨应用数据共享

2. **SQLite数据库**：使用SQLiteOpenHelper管理数据库，实现数据持久化

3. **自定义View**：实现了LinedEditText，在文本编辑区域显示线条

4. **Intent和IntentFilter**：使用Intent实现组件间通信，IntentFilter处理各种操作

5. **Activity生命周期**：正确处理Activity的各种生命周期事件

6. **API兼容性**：支持Android API 30+，处理了PipeDataWriter的兼容性问题

## 注意事项

1. 本应用的ContentProvider使用了"com.google.provider.NotePad"作为authority，在实际开发中应使用自己的包名作为authority

2. 应用中的数据库操作在UI线程中执行，这在实际应用中应避免，应使用AsyncQueryHandler或AsyncTask在后台线程中执行

3. 应用中的权限配置可能需要根据实际需求进行调整

## 许可证

本项目基于Apache License 2.0许可证开源，详见LICENSE文件。