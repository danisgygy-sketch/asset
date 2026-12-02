using UnityEditor;
using UnityEngine;

namespace SF.Tools
{
    // Soundtrack tracks stream from disk (low memory); ambience beds are small and stay compressed in memory. All use Vorbis.
    public class AudioImport : AssetPostprocessor
    {
        void OnPreprocessAudio()
        {
            if (!assetPath.StartsWith("Assets/Resources/Audio/")) return; var imp = (AudioImporter)assetImporter; bool music = System.IO.Path.GetFileName(assetPath).StartsWith("music");
            var s = new AudioImporterSampleSettings { loadType = music ? AudioClipLoadType.Streaming : AudioClipLoadType.CompressedInMemory, compressionFormat = AudioCompressionFormat.Vorbis, quality = music ? .85f : .7f, sampleRateSetting = AudioSampleRateSetting.PreserveSampleRate };
            imp.defaultSampleSettings = s; imp.forceToMono = false; imp.loadInBackground = true;
        }
    }
}
