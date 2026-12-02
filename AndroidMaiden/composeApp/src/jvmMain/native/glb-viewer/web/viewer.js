import * as THREE from 'three';
import { GLTFLoader } from './vendor/three/examples/jsm/loaders/GLTFLoader.js';
import { OrbitControls } from './vendor/three/examples/jsm/controls/OrbitControls.js';

const $ = id => document.getElementById(id);
const stage = $('stage');
const models = $('models');
const scene = new THREE.Scene();
scene.background = new THREE.Color(0x18222b);
scene.add(new THREE.HemisphereLight(0xf1f8ff, 0x90978b, 2.1));
for (const [color, strength, x, y, z] of [[0xffeed8, 2.3, 3, 5, 4], [0xb9ddff, 1.2, -4, 2, -4]]) {
    const light = new THREE.DirectionalLight(color, strength);
    light.position.set(x, y, z);
    scene.add(light);
}
scene.add(new THREE.GridHelper(10, 40, 0x496268, 0x2b3b43));
const pivot = new THREE.Group();
scene.add(pivot);

let renderer;
try {
    renderer = new THREE.WebGLRenderer({ antialias: true });
} catch (error) {
    $('status').textContent = 'WebGL 2 is unavailable on this Mac.';
    throw error;
}
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
stage.prepend(renderer.domElement);
const camera = new THREE.PerspectiveCamera(36, 1, 0.02, 60);
const orbit = new OrbitControls(camera, renderer.domElement);
orbit.minDistance = 0.9;
orbit.maxDistance = 16;
orbit.enableDamping = true;
const loader = new GLTFLoader();
let request = 0;
let selected;
let loaded;
let clips = [];
let mixer;
let action;
let playing = false;
let moving = false;
let head;
let headRestored;
let nodStarted;
let lastFrame;
let drag;
const horizontal = new THREE.Vector3();
const vertical = new THREE.Vector3();

function updateReadout() {
    if (!loaded) return;
    const angle = ((Math.round(THREE.MathUtils.radToDeg(orbit.getAzimuthalAngle())) % 360) + 360) % 360;
    const p = pivot.position;
    $('transform').value = `Orbit ${angle}° · Position ${p.x.toFixed(2)}, ${p.y.toFixed(2)}, ${p.z.toFixed(2)}`;
}

function reset() {
    orbit.enableDamping = false;
    orbit.update();
    pivot.position.set(0, 0, 0);
    orbit.target.set(0, 1, 0);
    const fit = Math.max(1, 0.75 / camera.aspect);
    camera.position.set(0, 1.37, 4.2 * fit);
    orbit.update();
    orbit.enableDamping = true;
    updateReadout();
}
orbit.addEventListener('change', updateReadout);
new ResizeObserver(() => {
    if (!stage.clientWidth || !stage.clientHeight) return;
    camera.aspect = stage.clientWidth / stage.clientHeight;
    camera.updateProjectionMatrix();
    renderer.setSize(stage.clientWidth, stage.clientHeight, false);
}).observe(stage);

function release(root) {
    const textures = new Set();
    root.traverse(object => {
        object.skeleton?.dispose();
        object.geometry?.dispose();
        for (const material of [object.material].flat().filter(Boolean)) {
            for (const value of Object.values(material)) if (value?.isTexture) textures.add(value);
            material.dispose();
        }
    });
    for (const texture of textures) {
        if (typeof ImageBitmap !== 'undefined' && texture.image instanceof ImageBitmap) texture.image.close();
        texture.dispose();
    }
}

function clearModel() {
    if (loaded) {
        mixer?.stopAllAction();
        mixer?.uncacheRoot(loaded);
        pivot.remove(loaded);
        release(loaded);
    }
    loaded = mixer = action = head = headRestored = nodStarted = undefined;
    playing = false;
    clips = [];
    $('rig').hidden = true;
    $('transform').hidden = true;
}

function setPlaying(next) {
    playing = next;
    if (action) action.paused = !next;
    $('play').textContent = next ? 'Pause' : 'Play';
}

function setClip(index) {
    mixer.stopAllAction();
    action = mixer.clipAction(clips[index]);
    action.reset().play();
    action.timeScale = Number($('speed').value);
    $('time').max = action.getClip().duration;
    mixer.update(0);
    setPlaying(false);
    updateTime();
}

function updateTime() {
    if (!action) return;
    $('time').value = action.time;
    $('time-label').value = `${action.time.toFixed(2)} s`;
}

async function select(entry) {
    const token = ++request;
    selected = entry?.key;
    for (const button of models.children) button.setAttribute('aria-current', button.dataset.key === selected);
    clearModel();
    $('status').hidden = false;
    $('model-title').textContent = entry?.name ?? 'Model preview';
    $('model-type').hidden = !entry;
    $('model-type').textContent = entry?.rigged ? 'Rigged' : 'Static';
    if (!entry) {
        $('status').textContent = 'Choose a folder containing GLB models.';
        return;
    }
    $('status').textContent = 'Loading model…';
    try {
        const response = await fetch(`./model/${entry.id}`);
        if (!response.ok) throw new Error('Model file is unavailable');
        const gltf = await loader.parseAsync(await response.arrayBuffer(), '');
        if (token !== request) {
            release(gltf.scene);
            return;
        }
        loaded = gltf.scene;
        const bounds = new THREE.Box3().setFromObject(loaded, true);
        if (bounds.isEmpty()) throw new Error('Model has no visible geometry');
        const center = bounds.getCenter(new THREE.Vector3());
        const size = bounds.getSize(new THREE.Vector3());
        const scale = 2 / Math.max(size.x, size.y, size.z);
        loaded.scale.multiplyScalar(scale);
        loaded.position.multiplyScalar(scale).sub(new THREE.Vector3(center.x, bounds.min.y, center.z).multiplyScalar(scale));
        pivot.add(loaded);
        reset();
        $('transform').hidden = false;
        $('status').hidden = true;
        if (entry.rigged) {
            clips = gltf.animations.filter(clip => clip.duration > 0);
            $('rig').hidden = false;
            $('animation').hidden = clips.length === 0;
            loaded.traverse(object => {
                if (!head && object.isBone && /(^|[:_.])head$/i.test(object.name)) head = object;
            });
            $('nod').hidden = !head;
            $('rig-status').textContent = clips.length ? '' : 'This rig has no authored clips.';
            if (clips.length) {
                mixer = new THREE.AnimationMixer(loaded);
                $('clip').replaceChildren(...clips.map((clip, index) =>
                    new Option(clip.name || `Clip ${index + 1}`, index)));
                setClip(0);
            }
        }
    } catch (error) {
        if (token !== request) return;
        clearModel();
        $('status').hidden = false;
        $('status').textContent = `Could not open this GLB. ${error.message}`;
    }
}

window.refreshLibrary = async () => {
    try {
        const response = await fetch('./catalog');
        const catalog = await response.json();
        $('folder').textContent = catalog.folder || 'No folder selected';
        $('library-status').textContent = catalog.skipped ? `${catalog.skipped} unsupported or unreadable files skipped.` : '';
        models.replaceChildren(...catalog.models.map(model => {
            const button = document.createElement('button');
            button.dataset.key = model.key;
            button.title = model.fileName;
            const title = document.createElement('strong');
            title.textContent = model.name;
            const detail = document.createElement('small');
            detail.textContent = model.rigged ? `Rigged · ${model.clipCount} ${model.clipCount === 1 ? 'clip' : 'clips'}` : 'Static model';
            button.append(title, detail);
            button.addEventListener('click', () => select(model));
            return button;
        }));
        select(catalog.models.find(item => item.key === selected) ??
            catalog.models.find(item => item.rigged) ?? catalog.models[0]);
    } catch {
        $('status').textContent = 'The local model library could not be read.';
    }
};
$('choose').onclick = () => window.webkit.messageHandlers.library.postMessage('choose');
$('refresh').onclick = () => window.webkit.messageHandlers.library.postMessage('refresh');
$('play').onclick = () => setPlaying(!playing);
$('clip').onchange = () => setClip(Number($('clip').value));
$('speed').onchange = () => { if (action) action.timeScale = Number($('speed').value); };
$('time').oninput = () => {
    if (!action) return;
    setPlaying(false);
    action.time = Number($('time').value);
    mixer.update(0);
    updateTime();
};
$('nod').onclick = () => { nodStarted = performance.now(); $('rig-status').textContent = 'Nodding'; };

function setMove(next) {
    moving = next;
    orbit.enableRotate = orbit.enablePan = !next;
    stage.classList.toggle('moving', next);
    $('orbit').setAttribute('aria-pressed', !next);
    $('move').setAttribute('aria-pressed', next);
}
function rotate(radians) {
    const offset = camera.position.clone().sub(orbit.target);
    offset.applyAxisAngle(camera.up, radians);
    camera.position.copy(orbit.target).add(offset);
    orbit.update();
}
function zoom(factor) {
    const offset = camera.position.clone().sub(orbit.target);
    offset.setLength(THREE.MathUtils.clamp(offset.length() * factor, orbit.minDistance, orbit.maxDistance));
    camera.position.copy(orbit.target).add(offset);
    orbit.update();
}
function moveModel(dx, dy) {
    if (!loaded) return;
    horizontal.set(1, 0, 0).applyQuaternion(camera.quaternion);
    vertical.set(0, 1, 0).applyQuaternion(camera.quaternion);
    pivot.position.addScaledVector(horizontal, dx).addScaledVector(vertical, dy).clampLength(0, 3);
    updateReadout();
}
const canvas = renderer.domElement;
canvas.addEventListener('pointerdown', event => {
    stage.focus({ preventScroll: true });
    if (!moving || event.button !== 0) return;
    drag = { id: event.pointerId, x: event.clientX, y: event.clientY };
    canvas.setPointerCapture(event.pointerId);
});
canvas.addEventListener('pointermove', event => {
    if (!drag || event.pointerId !== drag.id) return;
    const unit = 2 * camera.position.distanceTo(orbit.target) * Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)) / stage.clientHeight;
    moveModel((event.clientX - drag.x) * unit, (drag.y - event.clientY) * unit);
    drag.x = event.clientX;
    drag.y = event.clientY;
});
canvas.addEventListener('lostpointercapture', () => { drag = undefined; });
stage.addEventListener('keydown', event => {
    const directions = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, 1], ArrowDown: [0, -1] };
    if (!(event.key in directions)) return;
    event.preventDefault();
    const [x, y] = directions[event.key];
    if (moving) moveModel(x * 0.13, y * 0.13);
    else if (x) rotate(x * Math.PI / 12);
    else zoom(y > 0 ? 0.85 : 1.18);
});
$('orbit').onclick = () => setMove(false);
$('move').onclick = () => setMove(true);
$('left').onclick = () => rotate(-Math.PI / 4);
$('right').onclick = () => rotate(Math.PI / 4);
$('in').onclick = () => zoom(0.82);
$('out').onclick = () => zoom(1.22);
$('reset').onclick = reset;
document.addEventListener('visibilitychange', () => { lastFrame = undefined; });
renderer.setAnimationLoop(now => {
    if (document.hidden) { lastFrame = undefined; return; }
    const dt = lastFrame == null ? 0 : Math.min((now - lastFrame) / 1000, 0.05);
    lastFrame = now;
    if (headRestored) {
        head.quaternion.copy(headRestored);
        headRestored = undefined;
    }
    if (mixer && playing) {
        mixer.update(dt);
        updateTime();
    }
    if (head && nodStarted != null) {
        const progress = (now - nodStarted) / 600;
        if (progress < 1) {
            headRestored = head.quaternion.clone();
            const axis = new THREE.Vector3(1, 0, 0);
            axis.applyQuaternion(head.parent.getWorldQuaternion(new THREE.Quaternion()).invert());
            head.quaternion.premultiply(new THREE.Quaternion().setFromAxisAngle(axis, 0.21 * Math.sin(Math.PI * Math.max(0, progress))));
        } else {
            nodStarted = undefined;
            $('rig-status').textContent = '';
        }
    }
    orbit.update();
    renderer.render(scene, camera);
});
reset();
window.refreshLibrary();
