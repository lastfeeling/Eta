package io.github.mangi.eta.ui.screens.providers

import io.github.mangi.eta.agent.model.provider.CustomHeaderFilter
import io.github.mangi.eta.data.model.CustomHeader
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderModelEditAndHeadersTest {

    @Test
    fun modelKindDerivesChatImageEmbeddingAndMultimodalChat() {
        val chatModel = Model(
            id = "chat-1",
            modelId = "gpt-5.4",
            displayName = "GPT-5.4",
        )
        assertEquals(ModelKind.CHAT, chatModel.modelKind)
        assertTrue(chatModel.supportsTextInput)
        assertTrue(chatModel.supportsTextOutput)
        assertFalse(chatModel.supportsImageOutput)

        val imageModel = Model(
            id = "img-1",
            modelId = "gpt-image-1",
            displayName = "GPT Image 1",
            outputModalities = listOf(Model.IMAGE_MODALITY),
        )
        assertEquals(ModelKind.IMAGE, imageModel.modelKind)
        assertFalse(imageModel.supportsTextOutput)
        assertTrue(imageModel.supportsImageOutput)

        val embeddingModel = Model(
            id = "emb-1",
            modelId = "text-embedding-3-large",
            displayName = "Text Embedding 3 Large",
            outputModalities = listOf(Model.EMBEDDING_MODALITY),
        )
        assertEquals(ModelKind.EMBEDDING, embeddingModel.modelKind)
        assertFalse(embeddingModel.supportsTextOutput)
        assertFalse(embeddingModel.supportsImageOutput)

        val multimodalChatModel = Model(
            id = "mm-1",
            modelId = "gemini-2.5-flash-image",
            displayName = "Gemini 2.5 Flash Image",
            inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
            outputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
        )
        assertEquals(ModelKind.CHAT, multimodalChatModel.modelKind)
        assertTrue(multimodalChatModel.supportsVision)
        assertTrue(multimodalChatModel.supportsTextOutput)
        assertTrue(multimodalChatModel.supportsImageOutput)
    }

    @Test
    fun buildModelModalitiesAndCapabilitiesUpdatesChatVisionAndTools() {
        val visionChat = buildModelModalitiesAndCapabilities(
            modelKind = ModelKind.CHAT,
            textInput = true,
            imageInput = true,
            textOutput = true,
            imageOutput = false,
            toolsEnabled = true,
        )
        assertEquals(listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY), visionChat.inputModalities)
        assertEquals(listOf(Model.TEXT_MODALITY), visionChat.outputModalities)
        assertTrue(visionChat.attachment)
        assertTrue(visionChat.toolCall)

        val savedVisionModel = Model(
            id = "m1",
            modelId = "claude-sonnet-4",
            displayName = "Claude Sonnet 4",
            inputModalities = visionChat.inputModalities,
            outputModalities = visionChat.outputModalities,
            attachment = visionChat.attachment,
            toolCall = visionChat.toolCall,
        )
        assertEquals(ModelKind.CHAT, savedVisionModel.modelKind)
        assertTrue(savedVisionModel.supportsVision)
        assertFalse(savedVisionModel.isKnownTextOnly)
        assertTrue(savedVisionModel.supportsTools)

        val textOnlyMultimodalOut = buildModelModalitiesAndCapabilities(
            modelKind = ModelKind.CHAT,
            textInput = true,
            imageInput = false,
            textOutput = true,
            imageOutput = true,
            toolsEnabled = false,
        )
        assertEquals(listOf(Model.TEXT_MODALITY), textOnlyMultimodalOut.inputModalities)
        assertEquals(listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY), textOnlyMultimodalOut.outputModalities)
        assertFalse(textOnlyMultimodalOut.attachment)
        assertFalse(textOnlyMultimodalOut.toolCall)

        val savedTextOnlyModel = Model(
            id = "m2",
            modelId = "gemini-image-chat",
            displayName = "Gemini Image Chat",
            inputModalities = textOnlyMultimodalOut.inputModalities,
            outputModalities = textOnlyMultimodalOut.outputModalities,
            attachment = textOnlyMultimodalOut.attachment,
            toolCall = textOnlyMultimodalOut.toolCall,
        )
        assertEquals(ModelKind.CHAT, savedTextOnlyModel.modelKind)
        assertFalse(savedTextOnlyModel.supportsVision)
        assertTrue(savedTextOnlyModel.isKnownTextOnly)
        assertFalse(savedTextOnlyModel.supportsTools)
    }

    @Test
    fun buildModelModalitiesAndCapabilitiesHandlesImageEmbeddingAndEmptyFallbacks() {
        val imageSpec = buildModelModalitiesAndCapabilities(
            modelKind = ModelKind.IMAGE,
            textInput = true,
            imageInput = true,
            textOutput = false,
            imageOutput = true,
            toolsEnabled = false,
        )
        assertEquals(listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY), imageSpec.inputModalities)
        assertEquals(listOf(Model.IMAGE_MODALITY), imageSpec.outputModalities)
        assertTrue(imageSpec.attachment)
        assertFalse(imageSpec.toolCall)
        val imageModel = Model(
            id = "img",
            modelId = "gpt-image-1",
            displayName = "GPT Image 1",
            inputModalities = imageSpec.inputModalities,
            outputModalities = imageSpec.outputModalities,
            attachment = imageSpec.attachment,
            toolCall = imageSpec.toolCall,
        )
        assertEquals(ModelKind.IMAGE, imageModel.modelKind)
        assertTrue(imageModel.supportsVision)

        val embeddingSpec = buildModelModalitiesAndCapabilities(
            modelKind = ModelKind.EMBEDDING,
            textInput = true,
            imageInput = false,
            textOutput = true,
            imageOutput = true,
            toolsEnabled = true,
        )
        assertEquals(listOf(Model.TEXT_MODALITY), embeddingSpec.inputModalities)
        assertEquals(listOf(Model.EMBEDDING_MODALITY), embeddingSpec.outputModalities)
        assertFalse(embeddingSpec.attachment)
        assertFalse(embeddingSpec.toolCall)
        val embeddingModel = Model(
            id = "emb",
            modelId = "text-embedding-3-small",
            displayName = "Embedding",
            inputModalities = embeddingSpec.inputModalities,
            outputModalities = embeddingSpec.outputModalities,
            attachment = embeddingSpec.attachment,
            toolCall = embeddingSpec.toolCall,
        )
        assertEquals(ModelKind.EMBEDDING, embeddingModel.modelKind)
        assertFalse(embeddingModel.supportsTools)

        val fallbackSpec = buildModelModalitiesAndCapabilities(
            modelKind = ModelKind.CHAT,
            textInput = false,
            imageInput = false,
            textOutput = false,
            imageOutput = false,
            toolsEnabled = false,
        )
        assertEquals(listOf(Model.TEXT_MODALITY), fallbackSpec.inputModalities)
        assertEquals(listOf(Model.TEXT_MODALITY), fallbackSpec.outputModalities)
        assertFalse(fallbackSpec.attachment)
    }

    @Test
    fun commonHeaderPresetsAreNonEmptyUniqueAndValidUnderCustomHeaderFilter() {
        assertTrue(commonHeaderPresets.isNotEmpty())
        assertEquals(
            commonHeaderPresets.size,
            commonHeaderPresets.map(String::lowercase).toSet().size,
        )
        commonHeaderPresets.forEach { preset ->
            assertFalse(
                "Header preset '$preset' must not be forbidden by CustomHeaderFilter",
                CustomHeaderFilter.isForbidden(preset),
            )
        }
        val sampleHeaders = commonHeaderPresets.map { name ->
            CustomHeader(name = name, value = "eta-test-value")
        }
        assertNull(CustomHeaderFilter.validationError(sampleHeaders))
        assertEquals(sampleHeaders, CustomHeaderFilter.sanitize(sampleHeaders))
    }
}
