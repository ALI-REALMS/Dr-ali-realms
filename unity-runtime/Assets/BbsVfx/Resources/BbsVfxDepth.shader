Shader "Hidden/BBSVFX/ParticleDepth"
{
    Properties
    {
        _BbsZTest ("ZTest", Float) = 4
    }
    SubShader
    {
        Cull Off ZWrite On ZTest [_BbsZTest]
        Pass
        {
            HLSLPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #include "UnityCG.cginc"

            sampler2D _BbsMainTex;
            float4 _BbsUvTransform;
            float4x4 _BbsClipFromWorld;
            float _BbsAlphaCutoff;

            struct Input { float4 vertex : POSITION; float2 uv : TEXCOORD0; float4 color : COLOR; };
            struct Output { float4 position : SV_POSITION; float2 uv : TEXCOORD0; float alpha : TEXCOORD1; float2 depth : TEXCOORD2; };

            Output vert(Input v)
            {
                Output o;
                o.position = UnityObjectToClipPos(v.vertex);
                o.uv = v.uv * _BbsUvTransform.xy + _BbsUvTransform.zw;
                o.alpha = v.color.a;
                float4 clipPosition = mul(_BbsClipFromWorld, mul(unity_ObjectToWorld, v.vertex));
                o.depth = clipPosition.zw;
                return o;
            }

            float frag(Output i) : SV_Target
            {
                clip(tex2D(_BbsMainTex, i.uv).a * i.alpha - _BbsAlphaCutoff);
                return saturate(0.5 + 0.5 * i.depth.x / i.depth.y);
            }
            ENDHLSL
        }
    }
}
