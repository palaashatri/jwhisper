package com.jwhisper.model;

import java.util.List;
import java.util.Optional;

/** Revision-pinned model list. Every file carries its exact size and SHA-256. */
public final class ModelCatalog {
    private static final String TINY_EN_REVISION = "3a6d57ee9c665610614068e8592d8baee0188181";
    private static final String BASE_EN_REVISION = "51eefc0af78b103839eda9e7e4f4186acc6517fe";
    private static final String SMALL_EN_REVISION = "e90fd4d427f745ae9beec2560f26dbd71aaa10f2";
    private static final String MEDIUM_REVISION = "d3978248a6b5de6df7ec29ddfbde3993845fa806";
    private static final String LARGE_V3_REVISION = "3b6257ad5e67aa523c7c07f4fea04d445eecc4a6";
    private static final String TURBO_REVISION = "360ebcde2559d60bb474678be3c1de9ef347d01a";

    private static final List<ModelFile> TINY_EN_METADATA = List.of(
            file("config.json", 2_197L,
                    "251ea843b5901a99efa58c0b99b8052c6019aa3e7d2baf46693a1128ff606233"),
            file("generation_config.json", 1_646L,
                    "7b2e8451ed5f118e75fdd991409d72119d21d2fef1eba9723f68fb9c57fe5dc9"),
            file("preprocessor_config.json", 339L,
                    "a6a76d28c93edb273669eb9e0b0636a2bddbb1272c3261e47b7ca6dfdbac1b8d"),
            file("tokenizer_config.json", 282_662L,
                    "93879c3dccdd4b976f709acd85b44778873f30c275e67026f30ca1e4c975230c"),
            file("tokenizer.json", 2_405_679L,
                    "5eb60cec1e77aeeb6869a2bb5a8e01a84c3fe5d072d75369343021fe6f5310d0"));

    private static final List<ModelFile> BASE_EN_METADATA = List.of(
            file("config.json", 2_197L,
                    "c8a0de5ed8a083565a4319db29d0c210fda35b4d6076c2d711cae53ae00f3cb1"),
            file("generation_config.json", 1_556L,
                    "3479b1f44a07e41db799e22599222fee5816738036def94a39841cb9cdbb4120"),
            file("preprocessor_config.json", 339L,
                    "a6a76d28c93edb273669eb9e0b0636a2bddbb1272c3261e47b7ca6dfdbac1b8d"),
            file("tokenizer_config.json", 282_662L,
                    "93879c3dccdd4b976f709acd85b44778873f30c275e67026f30ca1e4c975230c"),
            file("tokenizer.json", 2_405_679L,
                    "5eb60cec1e77aeeb6869a2bb5a8e01a84c3fe5d072d75369343021fe6f5310d0"));

    private static final List<ModelFile> SMALL_EN_METADATA = List.of(
            file("config.json", 2_203L,
                    "8825c4174cb86f94d9fa67614942f8aa17bfbbdf2fae5426d4adfd0bc5893c43"),
            file("generation_config.json", 1_956L,
                    "5490747ca976d6b3765280a0697d66489020c2afa6e754244d9cd093e1639331"),
            file("preprocessor_config.json", 339L,
                    "a6a76d28c93edb273669eb9e0b0636a2bddbb1272c3261e47b7ca6dfdbac1b8d"),
            file("tokenizer_config.json", 282_662L,
                    "93879c3dccdd4b976f709acd85b44778873f30c275e67026f30ca1e4c975230c"),
            file("tokenizer.json", 2_405_679L,
                    "5eb60cec1e77aeeb6869a2bb5a8e01a84c3fe5d072d75369343021fe6f5310d0"));

    private static final List<ModelFile> MEDIUM_METADATA = List.of(
            file("config.json", 1_389L,
                    "6f05735b8279a8eaadf51b276909151687cb94dc6d1eb2a32e6e9bfd36ea1c49"),
            file("generation_config.json", 3_780L,
                    "060a0ba092ee90ee7124d00c00376ded564e6e4edf3f2c4a19a1a35076a1b91c"),
            file("preprocessor_config.json", 339L,
                    "a6a76d28c93edb273669eb9e0b0636a2bddbb1272c3261e47b7ca6dfdbac1b8d"),
            file("tokenizer_config.json", 282_713L,
                    "21a4fc0483c14b87f4e0bbc177a9a357479bfa7c95aaf21ad53d71e9c5afafb9"),
            file("tokenizer.json", 3_930_494L,
                    "7b469ff15eb7816315aa45eec391f5943d639b9d73d110f5c003df5192fd54e3"));

    private static final List<ModelFile> LARGE_V3_METADATA = List.of(
            file("config.json", 1_288L,
                    "a306bdf86d5f79595082755649214d8ba2b4e2cb2a7c124c6325c3acb7abf303"),
            file("generation_config.json", 3_896L,
                    "33ff6901e35fd6ff9d7ac219a7c88118d383dac59f4a48c1bca46b86a11e20c9"),
            file("preprocessor_config.json", 340L,
                    "7ccc62c6f2765af1f3b46c00c9b5894426835a05021c8b9c01eecb6dfb542711"),
            file("tokenizer_config.json", 282_873L,
                    "3c75940dfce3a294fca7041a5faff011677f1b68fa85e47511bb8cf6dccaded6"),
            file("tokenizer.json", 3_930_645L,
                    "5c1bf30c9e716e1477bedef846b01be0013daecb89e9e3ef7ab89b23c178df1b"));

    private static final List<ModelFile> LARGE_V3_TURBO_METADATA = List.of(
            file("config.json", 1_332L,
                    "35cd83669f75bc2867f3b3a4461850392d5e308cd6ea951c3700539883c28df1"),
            file("generation_config.json", 3_897L,
                    "16f95291d2f47c944d3c2b19390bba7965666555c1ea2a0bdc850d1fab45612f"),
            file("preprocessor_config.json", 340L,
                    "7ccc62c6f2765af1f3b46c00c9b5894426835a05021c8b9c01eecb6dfb542711"),
            file("tokenizer_config.json", 282_843L,
                    "844b642c73a91359722f47b35705f7174686df33d252695d8572cf9ac03a6389"),
            file("tokenizer.json", 2_480_617L,
                    "6d8cbd7cd0d8d5815e478dac67b85a26bbe77c1f5e0c6d76d1ce2abc0e5f21ca"));

    private static final List<ModelDescriptor> AVAILABLE = List.of(
            model("tiny.en", "onnx-community/whisper-tiny.en", TINY_EN_REVISION,
                    "Fast English model", 267_630_924L, "FP32 ONNX",
                    TINY_EN_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 32_904_992L,
                            "8c361b9430a5ef6619ee64b7fe06c725df19f36d508cc8b847064b34a888a3fe"),
                    file("onnx/decoder_model.onnx", 118_395_947L,
                            "14f1d425a4821feeba77cf93eeeaf812ca816f2e3fec382b4f0fa93d29de710e"),
                    file("onnx/decoder_with_past_model.onnx", 113_637_462L,
                            "0ed76a8f8b9448c9eb74ad07549b65285d29dd36f4e42911fc65d67becbe9458"))),
            model("tiny.en-int8", "onnx-community/whisper-tiny.en", TINY_EN_REVISION,
                    "Smallest download, English, quantized", 43_536_358L, "INT8 ONNX",
                    TINY_EN_METADATA, List.of(
                    file("onnx/encoder_model_int8.onnx", 10_124_977L,
                            "21712ecbe2d1078eaa206b41218a6dff945eb9ac0854b55fd584e8bc88b20368"),
                    file("onnx/decoder_model_merged_int8.onnx", 30_718_858L,
                            "c0592d0749413c960569e1c7fb806b060d5d18f3ebad4a95cbf9a77dc6e9be52"))),
            model("base.en", "onnx-community/whisper-base.en", BASE_EN_REVISION,
                    "Balanced English model", 489_093_633L, "FP32 ONNX",
                    BASE_EN_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 82_468_078L,
                            "1cc86302d480b061452d348638064383ab41b6f3333ddd0e423532d14edaf535"),
                    file("onnx/decoder_model.onnx", 208_287_676L,
                            "381195952316e01d2cd5f3e51611e56959e660909a1f636de151af13166d23cc"),
                    file("onnx/decoder_with_past_model.onnx", 195_645_446L,
                            "308f41bf5ec752330c2ac46cc5e5dac39a8510d144f4a717cf1de568e90cb0ce"))),
            model("base.en-int8", "onnx-community/whisper-base.en", BASE_EN_REVISION,
                    "Balanced English model, quantized", 79_586_533L, "INT8 ONNX",
                    BASE_EN_METADATA, List.of(
                    file("onnx/encoder_model_int8.onnx", 23_201_297L,
                            "3d4c91680a8050bc13b8fd0f9acc9deb19f6e535c83bbf58f13b2c7bbcdf8e8d"),
                    file("onnx/decoder_model_merged_int8.onnx", 53_692_803L,
                            "dd4761a3f7add26afda3512abff4706920404c2517e85a9f2ff090b0c0987909"))),
            model("small.en", "onnx-community/whisper-small.en", SMALL_EN_REVISION,
                    "More accurate English model", 1_528_495_483L, "FP32 ONNX",
                    SMALL_EN_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 352_825_870L,
                            "695836adae236d456605813b548bdab33df8924587e2252d7eba01cdfeb015b3"),
                    file("onnx/decoder_model.onnx", 614_861_932L,
                            "bed700d3e64f9bbc7852b2ddf7d83c3a0faa1baf6e760c8cf387379a75c7048a"),
                    file("onnx/decoder_with_past_model.onnx", 558_114_842L,
                            "c0d217aeda9eb1999dc8027bcae039456669001ee08a13a5656172ccd8c95f02"))),
            model("small.en-int8", "onnx-community/whisper-small.en", SMALL_EN_REVISION,
                    "More accurate English model, quantized", 251_769_042L, "INT8 ONNX",
                    SMALL_EN_METADATA, List.of(
                    file("onnx/encoder_model_int8.onnx", 92_326_127L,
                            "0a143c26b5aa5f549bef89a9363a56a5610a00985afe1e56443a71852bd642d4"),
                    file("onnx/decoder_model_merged_int8.onnx", 156_750_076L,
                            "29132c41903c252d0f2b9e59ee1e7d75f7d0b64d37f3e36d1ecc4a1a1af62953"))),
            model("medium", "onnx-community/whisper-medium-ONNX", MEDIUM_REVISION,
                    "High-quality multilingual transcription and translation", 4_686_513_467L, "FP32 ONNX",
                    MEDIUM_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 1_229_148_954L,
                            "1ba06650e954d3f43122dd3f946d3bf7deeb3aaaea0adac4db5e190fb0d0df6f"),
                    file("onnx/decoder_model.onnx", 1_827_383_235L,
                            "647acf8fcaabd2b8f02fdf0fd5a6e10509611de1891380ecc1ef6d7a6dde0b21"),
                    file("onnx/decoder_with_past_model.onnx", 1_625_762_563L,
                            "712f28742036a81a817aaf07c72623c01455044be951b0e20d675ef0b049e4a8"))),
            model("large-v3", "onnx-community/whisper-large-v3-ONNX", LARGE_V3_REVISION,
                    "Highest-quality multilingual model", 6_180_899_346L, "FP32 ONNX with external data",
                    LARGE_V3_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 412_412L,
                            "484baaed2f03c4e521650eba3f5228bd59728cbc18edb5aa1c5223a6b94ca491"),
                    file("onnx/encoder_model.onnx_data", 2_547_875_840L,
                            "8983477ea590e9a4f5f755b5117a8d7f952da3dc28e993dea0594d7693d411da"),
                    file("onnx/decoder_model_merged.onnx", 2_305_652L,
                            "31c3d7df27dad36be97dc6f5396ae96fdc9eafa51f7a6de816beb2ce71757bad"),
                    file("onnx/decoder_model_merged.onnx_data", 3_626_086_400L,
                            "69700fe5f05cae25e834e9f226e678aebbc18af13c5526ad81829489c357515d"))),
            model("large-v3-turbo", "onnx-community/whisper-large-v3-turbo", TURBO_REVISION,
                    "Modern high-throughput multilingual Whisper Turbo export", 3_874_266_348L, "FP32 ONNX with external encoder data",
                    LARGE_V3_TURBO_METADATA, List.of(
                    file("onnx/encoder_model.onnx", 439_254L,
                            "67241dccb6b4023e3e56b87e89a44077577f84c4f6fe3f629e3447dd27eabb59"),
                    file("onnx/encoder_model.onnx_data", 2_547_875_840L,
                            "c87f74d17ea85478cd563a614215868eff35a8a7ec4ff692d1edd49413f56f86"),
                    file("onnx/decoder_model.onnx", 687_820_062L,
                            "31aeaa936531239cc9d65b78cd603715f6462ffb404a4820d9da3935e340d053"),
                    file("onnx/decoder_with_past_model.onnx", 635_362_163L,
                            "16972348eb181304f80a5af5d9b40ca894ed016888162fbdf65a2ccd7f3bc0f5"))),
            model("large-v3-turbo-q4", "onnx-community/whisper-large-v3-turbo", TURBO_REVISION,
                    "Multilingual Turbo, quantized", 761_859_026L, "Q4 ONNX",
                    LARGE_V3_TURBO_METADATA, List.of(
                    file("onnx/encoder_model_q4.onnx", 424_942_775L,
                            "7e64b20dd7b556cb7a2c1c65d9fbf31af985323c006f993d2a9dd10083547d78"),
                    file("onnx/decoder_model_merged_q4.onnx", 334_147_222L,
                            "8b933ac24074a24a1635084d06a4ed37e387ef22d980f184a5fc27418e9ceeb8")))
    );

    private ModelCatalog() {}

    public static List<ModelDescriptor> availableModels() { return AVAILABLE; }

    public static Optional<ModelDescriptor> find(String id) {
        return AVAILABLE.stream().filter(model -> model.id().equals(id)).findFirst();
    }

    private static ModelFile file(String path, long bytes, String sha256) {
        return new ModelFile(path, bytes, sha256);
    }

    private static ModelDescriptor model(
            String id, String repository, String revision, String description, long totalBytes,
            String precision, List<ModelFile> metadata, List<ModelFile> weights
    ) {
        List<ModelFile> files = new java.util.ArrayList<>(metadata);
        files.addAll(weights);
        return new ModelDescriptor(
                id, id, repository, revision, description, totalBytes, files,
                "Whisper encoder-decoder", precision, "MIT (upstream Whisper)",
                repository + "@" + revision, "ONNX Runtime 1.26+");
    }
}
