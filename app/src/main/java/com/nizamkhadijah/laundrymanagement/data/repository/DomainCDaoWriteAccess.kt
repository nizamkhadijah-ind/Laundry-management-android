package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCOrderStatusWrite

@RepositoryOnlyDomainCDaoWrite
sealed interface DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object ProductionWorkflowWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object OnboardingWorkflowWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object OrderSnapshotWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object ProductionStageWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object ProductionTaskWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object QualityControlWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object OrderHandoverWriteAccess : DomainCDaoWriteAccess

@OptIn(RepositoryOnlyDomainCDaoWrite::class)
internal object IncidentAndReworkWriteAccess : DomainCDaoWriteAccess

@RepositoryOnlyDomainCOrderStatusWrite
sealed interface DomainCOrderStatusWriteAccess

@OptIn(RepositoryOnlyDomainCOrderStatusWrite::class)
internal object ProductionStageOrderStatusAccess : DomainCOrderStatusWriteAccess

@OptIn(RepositoryOnlyDomainCOrderStatusWrite::class)
internal object QualityControlOrderStatusAccess : DomainCOrderStatusWriteAccess

@OptIn(RepositoryOnlyDomainCOrderStatusWrite::class)
internal object OrderHandoverOrderStatusAccess : DomainCOrderStatusWriteAccess
