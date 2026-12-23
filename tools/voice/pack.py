"""Makes the file that Ultron opens in Settings > My own voice, from a voice that Piper trained and exported.

    pip install piper-tts onnx numpy soundfile sherpa-onnx==1.13.8
    python pack.py --model my_voice.onnx --config config.json --name "Dana" --consent consent.wav --out my_voice.zip

sherpa-onnx has to be the version in gradle/libs.versions.toml: from 2.0 on it cannot read English letters by itself any more.

It only works with an English voice. docs/MY_VOICE.md says why. --consent is the recording of the sentence of agreement. It is
checked for length and stays with you: only the fact that it exists goes into the file.
"""
import argparse, json, pathlib, shutil, sys, tempfile, zipfile

import onnx
import piper_tts
import soundfile

MOST = 150_000_000


def main():
    ask = argparse.ArgumentParser()
    for name in ("model", "config", "name", "consent", "out"):
        ask.add_argument("--" + name, required=True)
    args = ask.parse_args()

    seconds = soundfile.info(args.consent).duration
    if not 1.5 <= seconds <= 60:
        sys.exit(f"The consent recording is {seconds:.1f} seconds long. Record the whole sentence, and only it.")
    config = json.load(open(args.config, encoding="utf-8"))
    language = config["espeak"]["voice"]
    if not language.startswith("en"):
        sys.exit("Only English voices work for now. See docs/MY_VOICE.md.")
    if config.get("num_speakers", 1) != 1:
        sys.exit("The voice must have one speaker.")

    with tempfile.TemporaryDirectory() as folder:
        folder = pathlib.Path(folder)
        # sherpa-onnx, which runs the voice on the phone, reads these from inside the model.
        model = onnx.load(args.model)
        del model.metadata_props[:]
        facts = {"model_type": "vits", "comment": "piper", "language": "English", "voice": language, "has_espeak": 1, "n_speakers": 1, "sample_rate": config["audio"]["sample_rate"]}
        for key, value in facts.items():
            fact = model.metadata_props.add()
            fact.key, fact.value = key, str(value)
        onnx.save(model, folder / "model.onnx")
        with open(folder / "tokens.txt", "w", encoding="utf-8") as tokens:
            for symbol, ids in config["phoneme_id_map"].items():
                tokens.write(f"{symbol} {ids[0]}\n")
        # Only the English part of the pronunciation rules. All languages together are 18 MB.
        rules = pathlib.Path(piper_tts.__file__).parent / "espeak-ng-data"
        target = folder / "espeak-ng-data"
        target.mkdir()
        for name in ("phontab", "phonindex", "phondata", "phondata-manifest", "intonations", "en_dict"):
            if (rules / name).exists():
                shutil.copy(rules / name, target / name)
        (target / "lang" / "gmw").mkdir(parents=True)
        for one in (rules / "lang" / "gmw").glob("en*"):
            shutil.copy(one, target / "lang" / "gmw" / one.name)
        (folder / "voice.json").write_text(json.dumps({"ultron_voice": 1, "name": args.name.strip()[:30], "language": "en", "consent": True}, ensure_ascii=False), encoding="utf-8")
        test(folder, args.out)
        with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED) as out:
            for file in sorted(folder.rglob("*")):
                if file.is_file():
                    out.write(file, file.relative_to(folder).as_posix())
    size = pathlib.Path(args.out).stat().st_size
    if size > MOST:
        sys.exit(f"The file is {size / 1e6:.0f} MB, and Ultron opens up to {MOST / 1e6:.0f} MB. Train the 'medium' quality.")
    print(f"Ready: {args.out}, {size / 1e6:.0f} MB")


def test(folder, out):
    """Speaks one sentence with the same engine that the phone uses."""
    import sherpa_onnx
    voice = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(folder / "model.onnx"), tokens=str(folder / "tokens.txt"), data_dir=str(folder / "espeak-ng-data")), num_threads=2)))
    sound = voice.generate("Hello. I am Ultron, and this is my new voice.", sid=0, speed=1.0)
    if not len(sound.samples) or len(sound.samples) < sound.sample_rate:
        sys.exit("The voice made no sound.")
    sample = str(pathlib.Path(out).with_suffix(".sample.wav"))
    soundfile.write(sample, sound.samples, sound.sample_rate)
    print(f"Listen to {sample}")


main()
