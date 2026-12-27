package com.glueck.app.features.g5_experience_location.data

import androidx.core.content.FileProvider

/**
 * Isolated FileProvider for sharing C12 emergency card compact PDF reports generated in-memory
 * via [com.glueck.app.core.contracts.ShortReportRenderer].
 */
class G5ReportFileProvider : FileProvider()
