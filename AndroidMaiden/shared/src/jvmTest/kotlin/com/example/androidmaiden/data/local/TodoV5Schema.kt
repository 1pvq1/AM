package com.example.androidmaiden.data.local

/** Room-generated schema captured from the repository's v5 task database. */
internal val TODO_V5_SCHEMA = listOf(
    """CREATE TABLE IF NOT EXISTS `file_metadata` (`path` TEXT NOT NULL, `name` TEXT NOT NULL, `isDirectory` INTEGER NOT NULL, `lastModified` INTEGER NOT NULL, `size` INTEGER NOT NULL, `parentPath` TEXT NOT NULL, `mimeType` TEXT, `duration` INTEGER, `artist` TEXT, `album` TEXT, `bitrate` INTEGER, `width` INTEGER, `height` INTEGER, `excerptPath` TEXT, `metadataStatus` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `isTrash` INTEGER NOT NULL, PRIMARY KEY(`path`))""",
    """CREATE TABLE IF NOT EXISTS `tags` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `colorHex` TEXT NOT NULL)""",
    """CREATE TABLE IF NOT EXISTS `file_tag_xref` (`path` TEXT NOT NULL, `tagId` INTEGER NOT NULL, PRIMARY KEY(`path`, `tagId`), FOREIGN KEY(`path`) REFERENCES `file_metadata`(`path`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""",
    """CREATE INDEX IF NOT EXISTS `index_file_tag_xref_tagId` ON `file_tag_xref` (`tagId`)""",
    """CREATE TABLE IF NOT EXISTS `trash_metadata` (`originalPath` TEXT NOT NULL, `trashPath` TEXT NOT NULL, `deletedAt` INTEGER NOT NULL, `fileName` TEXT NOT NULL, `size` INTEGER NOT NULL, `isDirectory` INTEGER NOT NULL, PRIMARY KEY(`originalPath`))""",
    """CREATE TABLE IF NOT EXISTS `ChatSession` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `lastMessageAt` INTEGER NOT NULL, `providerId` TEXT, `isPinned` INTEGER NOT NULL, PRIMARY KEY(`id`))""",
    """CREATE TABLE IF NOT EXISTS `ChatMessageEntity` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` TEXT NOT NULL, `message` TEXT NOT NULL, `sender` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, FOREIGN KEY(`sessionId`) REFERENCES `ChatSession`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""",
    """CREATE INDEX IF NOT EXISTS `index_ChatMessageEntity_sessionId` ON `ChatMessageEntity` (`sessionId`)""",
    """CREATE TABLE IF NOT EXISTS `todos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, `isChecked` INTEGER NOT NULL, `category` TEXT, `priority` TEXT NOT NULL, `dueDate` INTEGER, `reminderTime` INTEGER, `reminderFrequency` TEXT, `createdAt` INTEGER NOT NULL)"""
)
