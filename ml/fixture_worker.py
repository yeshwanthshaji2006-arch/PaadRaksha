"""Read packed ARGB bytes from JVM memory. No photos written to disk."""
import sys
from pathlib import Path
import numpy as np
import tensorflow as tf
m=tf.lite.Interpreter(model_path=str(Path("app/src/main/assets/wound_classifier.tflite")),num_threads=1)
m.allocate_tensors()
i=m.get_input_details()[0]
o=m.get_output_details()[0]
assert i["dtype"]==np.float32 and list(i["shape"])==[1,224,224,3] and list(o["shape"])==[1,1]
while True:
    raw=sys.stdin.buffer.read(224*224*4)
    if not raw: break
    rgb=np.frombuffer(raw,np.uint8).reshape(1,224,224,4)[:,:,:,1:].astype(np.float32)
    m.set_tensor(i["index"],rgb)
    m.invoke()
    print(float(m.get_tensor(o["index"]).item()),flush=True)
