package org.tasks.sync.microsoft

import javax.inject.Inject

class MicrosoftTokenProvider @Inject constructor(
    msal: MsalClient,
) : MicrosoftTokenSource by msal
