package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite

@RepositoryOnlyDomainGDaoWrite
sealed interface DomainGDaoWriteAccess

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
internal object BusinessSettingsRepositoryWriteAccess : DomainGDaoWriteAccess

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
internal object DomainGSeedWriteAccess : DomainGDaoWriteAccess
