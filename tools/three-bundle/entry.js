// Bundel Three.js untuk WebView Hikari (offline). Build ulang:
//   esbuild tools/three-bundle/entry.js --bundle --minify --format=iife --outfile=app/src/main/assets/three-bundle.js
// (three 0.176.0)
import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
window.THREE = THREE;
window.GLTFLoader = GLTFLoader;
