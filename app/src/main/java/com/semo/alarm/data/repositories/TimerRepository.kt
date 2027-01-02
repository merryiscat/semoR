package com.semo.alarm.data.repositories

import androidx.lifecycle.LiveData
import com.semo.alarm.data.dao.TimerTemplateDao
import com.semo.alarm.data.dao.TimerRoundDao
import com.semo.alarm.data.dao.TimerCategoryDao
import com.semo.alarm.data.entities.IntervalTimer
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.data.entities.TimerRound
import com.semo.alarm.data.entities.TimerCategory
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TimerRepository @Inject constructor(
    private val templateDao: TimerTemplateDao,
    private val roundDao: TimerRoundDao,
    private val categoryDao: TimerCategoryDao
) {
    
    // Template operations
    fun getAllTemplates(): LiveData<List<TimerTemplate>> {
        return templateDao.getAllTemplates()
    }
    
    fun getTemplatesByCategory(categoryId: Int): LiveData<List<TimerTemplate>> {
        return templateDao.getTemplatesByCategory(categoryId)
    }
    
    suspend fun getTemplatesByCategorySync(categoryId: Int): List<TimerTemplate> {
        return templateDao.getTemplatesByCategorySync(categoryId)
    }

    fun getIndependentTemplates(): LiveData<List<TimerTemplate>> {
        return templateDao.getIndependentTemplates()
    }

    suspend fun getIndependentTemplatesSync(): List<TimerTemplate> {
        return templateDao.getIndependentTemplatesSync()
    }
    
    fun getDefaultTemplates(): LiveData<List<TimerTemplate>> {
        return templateDao.getDefaultTemplates()
    }
    
    fun getCustomTemplates(): LiveData<List<TimerTemplate>> {
        return templateDao.getCustomTemplates()
    }
    
    suspend fun getTemplateById(id: Int): TimerTemplate? {
        return templateDao.getTemplateById(id)
    }
    
    /**
     * DB에 실행 중으로 적힌 타이머
     */
    suspend fun getRunningTemplates(): List<TimerTemplate> {
        return templateDao.getRunningTemplates()
    }
    
    suspend fun getMostUsedTemplates(limit: Int = 5): List<TimerTemplate> {
        return templateDao.getMostUsedTemplates(limit)
    }
    
    suspend fun getRecentTemplates(limit: Int = 5): List<TimerTemplate> {
        return templateDao.getRecentTemplates(limit)
    }
    
    suspend fun insertTemplate(template: TimerTemplate): Long {
        return templateDao.insertTemplate(template)
    }
    
    suspend fun insertTemplateWithRounds(template: TimerTemplate, rounds: List<TimerRound>): Long {
        val templateId = templateDao.insertTemplate(template)
        val roundsWithTemplateId = rounds.mapIndexed { index, round ->
            round.copy(templateId = templateId.toInt(), roundIndex = index)
        }
        roundDao.insertRounds(roundsWithTemplateId)
        return templateId
    }
    
    suspend fun updateTemplate(template: TimerTemplate) {
        templateDao.updateTemplate(template)
    }
    
    suspend fun deleteTemplate(template: TimerTemplate) {
        templateDao.deleteTemplate(template)
    }
    
    suspend fun deleteTemplate(templateId: Int) {
        templateDao.deleteTemplateById(templateId)
    }
    
    suspend fun incrementUsageCount(templateId: Int) {
        templateDao.incrementUsageCount(templateId)
    }
    
    suspend fun updateTemplateActiveState(templateId: Int, isActive: Boolean) {
        templateDao.updateActiveState(templateId, isActive)
    }
    
    suspend fun updateTimerState(templateId: Int, isRunning: Boolean, remainingSeconds: Int) {
        templateDao.updateTimerState(templateId, isRunning, remainingSeconds)
    }
    
    suspend fun searchTemplates(query: String): List<TimerTemplate> {
        return templateDao.searchTemplates("%$query%")
    }
    
    // Round operations
    suspend fun getRoundsByTemplateId(templateId: Int): List<TimerRound> {
        return roundDao.getRoundsByTemplateId(templateId)
    }
    
    fun getRoundsByTemplateIdLiveData(templateId: Int): LiveData<List<TimerRound>> {
        return roundDao.getRoundsByTemplateIdLiveData(templateId)
    }
    
    suspend fun insertRound(round: TimerRound): Long {
        return roundDao.insertRound(round)
    }
    
    suspend fun insertRounds(rounds: List<TimerRound>): List<Long> {
        return roundDao.insertRounds(rounds)
    }
    
    suspend fun updateRound(round: TimerRound) {
        roundDao.updateRound(round)
    }
    
    suspend fun deleteRound(round: TimerRound) {
        roundDao.deleteRound(round)
    }
    
    suspend fun reorderRounds(templateId: Int, roundIds: List<Int>) {
        roundDao.reorderRounds(templateId, roundIds)
    }
    
    // Combined operations
    suspend fun getIntervalTimer(templateId: Int): IntervalTimer? {
        val template = templateDao.getTemplateById(templateId) ?: return null
        val rounds = roundDao.getRoundsByTemplateId(templateId)
        
        return IntervalTimer(
            template = template,
            rounds = rounds,
            totalCycles = 1, // 기본값, 나중에 설정으로 변경 가능
            restBetweenCycles = 0,
            remainingTime = rounds.firstOrNull()?.duration ?: 0
        )
    }
    
    suspend fun createIntervalTimerFromTemplate(templateId: Int, totalCycles: Int = 1, restBetweenCycles: Int = 0): IntervalTimer? {
        val template = templateDao.getTemplateById(templateId) ?: return null
        val rounds = roundDao.getRoundsByTemplateId(templateId)
        
        return IntervalTimer(
            template = template,
            rounds = rounds,
            totalCycles = totalCycles,
            restBetweenCycles = restBetweenCycles,
            remainingTime = rounds.firstOrNull()?.duration ?: 0
        )
    }
    
    // Statistics and analytics
    suspend fun getTemplateStats(templateId: Int): com.semo.alarm.data.entities.RoundStats? {
        return roundDao.getRoundStats(templateId)
    }
    
    suspend fun getRoundTypeStats(templateId: Int): List<com.semo.alarm.data.entities.RoundTypeStats> {
        return roundDao.getRoundTypeStats(templateId)
    }
    
    suspend fun getCategoryStats(): List<com.semo.alarm.data.entities.CategoryStats> {
        return templateDao.getCategoryStats()
    }
    
    // Category operations
    fun getAllCategories(): LiveData<List<TimerCategory>> {
        return categoryDao.getAllCategories()
    }
    
    suspend fun getAllCategoriesSync(): List<TimerCategory> {
        return categoryDao.getAllCategoriesSync()
    }
    
    suspend fun getCategoryById(id: Int): TimerCategory? {
        return categoryDao.getCategoryById(id)
    }
    
    suspend fun getCategoryByName(name: String): TimerCategory? {
        return categoryDao.getCategoryByName(name)
    }
    
    suspend fun insertCategory(category: TimerCategory): Long {
        return categoryDao.insertCategory(category)
    }
    
    suspend fun insertCategories(categories: List<TimerCategory>): List<Long> {
        return categoryDao.insertCategories(categories)
    }
    
    suspend fun updateCategory(category: TimerCategory) {
        categoryDao.updateCategory(category)
    }
    
    suspend fun deleteCategory(category: TimerCategory) {
        categoryDao.deleteCategory(category)
    }
    
    suspend fun getCategoriesWithTemplateCount(): List<com.semo.alarm.data.dao.CategoryWithTemplateCount> {
        return categoryDao.getCategoriesWithTemplateCount()
    }
    
    suspend fun getDefaultCategoryCount(): Int {
        return categoryDao.getDefaultCategoryCount()
    }
    
    // Initialize default categories if needed
    suspend fun initializeDefaultCategoriesIfNeeded() {
        if (getDefaultCategoryCount() == 0) {
            insertCategories(TimerCategory.getDefaultCategories())
        }
    }
    
    // Insert timer template with rounds (transaction)
    suspend fun insertTimerTemplateWithRounds(template: TimerTemplate, rounds: List<TimerRound>) {
        val templateId = templateDao.insertTemplate(template)
        
        // Update rounds with the actual template ID
        val roundsWithTemplateId = rounds.map { round ->
            round.copy(templateId = templateId.toInt())
        }
        
        roundDao.insertRounds(roundsWithTemplateId)
    }
}