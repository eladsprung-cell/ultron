"""Makes the two small hearing files for Ultron: python3 build.py <empty folder>.

Hebrew: the encoder of ivrit.ai's Zipformer2 with 4 bits for each number instead of 8. Measured in docs/OFFLINE.md.
English: NVIDIA's small Conformer as it is, only compressed.
The app accepts exactly the files with these fingerprints, so a different result must not be published.
"""
import gzip, hashlib, os, sys, urllib.request

HUB = "https://huggingface.co"
HEBREW = f"{HUB}/ivrit-ai/zipformer2-66m-streaming-he/resolve/ee769a2a13b887f91572eec349458bfb0fe79e7a/onnx/encoder.onnx"
ENGLISH = f"{HUB}/csukuangfj/sherpa-onnx-nemo-ctc-en-conformer-small/resolve/808a1d9d688b060b008b4fb50817e0b1cb51e572"
WANTED = {
    "hebrew-encoder.gz": "2679e1440ea5f51444eee1d7630f3edb181c9609362dd13bab79a7ed82fa2821",
    "english.gz": "66cfde4ce0b6da9e1a4352e58f0c968f87da23070cf229c81ae0d520cddad2a2",
    "english-tokens.txt": "1adce7866285e6a4aac6208b120d5b8e4302b7cae5f2ae541c343097773fd988",
}
folder = sys.argv[1]


def path(name):
    return os.path.join(folder, name)


def small_hebrew():
    import onnx
    from onnxruntime.quantization import QuantType, quantize_dynamic
    from onnxruntime.quantization.matmul_nbits_quantizer import MatMulNBitsQuantizer
    urllib.request.urlretrieve(HEBREW, path("full"))
    four = MatMulNBitsQuantizer(onnx.load(path("full")), block_size=32, is_symmetric=True, accuracy_level=4)
    four.process()
    onnx.save(four.model.model, path("four"))
    quantize_dynamic(path("four"), path("small"), op_types_to_quantize=["MatMul"], weight_type=QuantType.QInt8)
    data = open(path("small"), "rb").read()
    for name in ("full", "four", "small"):
        os.remove(path(name))
    return data


files = {
    "hebrew-encoder.gz": small_hebrew(),
    "english.gz": urllib.request.urlopen(f"{ENGLISH}/model.int8.onnx").read(),
    "english-tokens.txt": urllib.request.urlopen(f"{ENGLISH}/tokens.txt").read(),
}
for name, data in files.items():
    got = hashlib.sha256(data).hexdigest()
    if got != WANTED[name]:
        sys.exit(f"{name}: {got} is not the file that was measured")
    out = gzip.compress(data, 9, mtime=0) if name.endswith(".gz") else data
    open(path(name), "wb").write(out)
    print(name, len(data), "->", len(out))
