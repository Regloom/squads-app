package com.squads.app.data.repository

import com.squads.app.data.MailApi
import com.squads.app.data.MailFolder
import com.squads.app.data.MailMessage
import com.squads.app.data.db.MailDao
import com.squads.app.data.db.toDomain
import com.squads.app.data.db.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailRepository
    @Inject
    constructor(
        private val mailApi: MailApi,
        private val mailDao: MailDao,
    ) {
        fun observeMail(): Flow<List<MailMessage>> = mailDao.observeMail().map { entities -> entities.map { it.toDomain() } }

        fun observeMailByFolder(folderId: String): Flow<List<MailMessage>> =
            mailDao.observeMailByFolder(folderId).map { entities -> entities.map { it.toDomain() } }

        /** Refreshes the first page of [folderId] and returns the next-page link, if any. */
        suspend fun refreshMail(folderId: String? = null): String? {
            val page = mailApi.getMailPage(folderId = folderId)
            val entities = page.messages.map { it.toEntity() }
            if (folderId != null) {
                mailDao.replaceMailInFolder(folderId, entities)
            } else {
                mailDao.insertMail(entities)
            }
            return page.nextLink
        }

        /** Appends the next page of messages into Room and returns the following next-page link. */
        suspend fun loadMoreMail(
            folderId: String?,
            nextLink: String,
        ): String? {
            val page = mailApi.getMailPage(folderId = folderId, nextLink = nextLink)
            mailDao.insertMail(page.messages.map { it.toEntity() })
            return page.nextLink
        }

        suspend fun getMailFolders(): List<MailFolder> = mailApi.getMailFolders()

        suspend fun getInboxFolderId(): String? = mailApi.getInboxFolderId()

        suspend fun setRead(
            messageId: String,
            isRead: Boolean,
        ) {
            mailDao.updateReadStatus(messageId, isRead)
            try {
                mailApi.setRead(messageId, isRead)
            } catch (e: Exception) {
                mailDao.updateReadStatus(messageId, !isRead)
                throw e
            }
        }

        suspend fun setFlagged(
            messageId: String,
            isFlagged: Boolean,
        ) {
            mailDao.updateFlagStatus(messageId, isFlagged)
            try {
                mailApi.setFlagged(messageId, isFlagged)
            } catch (e: Exception) {
                mailDao.updateFlagStatus(messageId, !isFlagged)
                throw e
            }
        }

        suspend fun deleteMail(messageId: String) {
            mailDao.deleteById(messageId)
            mailApi.deleteMessage(messageId)
        }

        suspend fun moveMail(
            messageId: String,
            destinationFolderId: String,
        ) {
            mailDao.moveToFolder(messageId, destinationFolderId)
            mailApi.moveMessage(messageId, destinationFolderId)
        }
    }
